package cliente;

import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import cliente.agentes.*;
import modelo.ConfiguracionSimulador;
import modelo.Escena;

// Proceso piso (cliente, sin ventanas): corre los agentes como hilos y se
// sincroniza con el maestro por TCP (recursos, migraciones, pausa y velocidad).
// Uso: java cliente.MainPiso <archivo.conf>
public class MainPiso {
    public static void main(String[] args) {
        ConfiguracionSimulador cfg;
        try {
            if (args.length < 1) {
                throw new IllegalArgumentException("uso: java cliente.MainPiso <archivo.conf>");
            }
            cfg = ConfiguracionSimulador.cargar(args[0]);
        } catch (IllegalArgumentException e) {
            System.err.println("Error de configuración: " + e.getMessage());
            System.exit(1);
            return;
        }

        RecursosPiso recursos = new RecursosPiso(cfg);
        ClienteMaestroTCP maestro = new ClienteMaestroTCP(cfg.hostMaestro, cfg.puertoMaestro);
        List<AgentePiso> agentes = new CopyOnWriteArrayList<>();
        AtomicBoolean cerrando = new AtomicBoolean(false);

        try {
            maestro.conectar(cfg.mCubiculosAuto);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        int piso = maestro.getIdPiso();
        System.out.println("[Piso " + piso + "] conectado");

        // Guardias: corren en todos los pisos
        for (int i = 1; i <= cfg.numGuardias; i++) {
            registrar(agentes, new AgenteGuardia(String.format("guard%d%02d", piso, i), recursos, cfg, maestro));
        }

        // El piso 1 es la entrada: espera a que estén conectados todos los pisos
        if (piso == 1) {
            int vistos = -1;
            try {
                while (!maestro.estaDetenido()) {
                    int n = maestro.pisos();
                    if (n >= cfg.pisos) {
                        break;
                    }
                    if (n != vistos) {
                        System.out.println("[Piso 1] esperando pisos: " + n + "/" + cfg.pisos);
                        vistos = n;
                    }
                    Thread.sleep(500);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                maestro.cerrarDefinitivo();
                return;
            }
            if (maestro.estaDetenido()) {
                return;
            }
            Random rnd = new Random();
            for (int i = 1; i <= cfg.numAutos; i++) {
                registrar(agentes, new AgenteAuto(String.format("car%03d", i), recursos, cfg, maestro,
                        AgentePiso.Fase.ENTRADA, estancia(cfg, rnd)));
            }
            for (int i = 1; i <= cfg.numCiclistas; i++) {
                registrar(agentes, new AgenteCiclista(String.format("bike%03d", i), recursos, cfg, maestro,
                        AgentePiso.Fase.ENTRADA, estancia(cfg, rnd)));
            }
            for (int i = 1; i <= cfg.numPeatones; i++) {
                registrar(agentes, new AgentePeaton(String.format("person%03d", i), recursos, cfg, maestro,
                        estancia(cfg, rnd)));
            }
        }

        for (AgentePiso a : agentes) {
            a.getHilo().start();
        }

        // Receptor: vehículos que migran a este piso por la rampa
        Thread receptor = new Thread(() -> {
            while (!maestro.estaDetenido() && !Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                if (maestro.estaPausado() || !maestro.estaConectado()) {
                    continue;
                }
                for (String rec : maestro.recibir()) {
                    AgentePiso a = crearMigrado(rec, recursos, cfg, maestro);
                    if (a != null) {
                        registrar(agentes, a);
                        a.getHilo().start();
                        System.out.println("[Piso " + maestro.getIdPiso() + "] recibe " + a.getId()
                                + " (" + a.getFase() + ")");
                    }
                }
            }
        }, "Receptor");
        receptor.setDaemon(false);

        // Reporte: purga migrados, publica la foto y sincroniza velocidad/pausa/detención.
        Thread reporte = new Thread(() -> {
            boolean avisoCaida = false;
            while (!maestro.estaDetenido() && !Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(300);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                agentes.removeIf(a -> a.isMigrado()
                        && a.getHilo() != null
                        && a.getEstadoThread() == Thread.State.TERMINATED);

                if (!maestro.estaConectado()) {
                    if (!avisoCaida) {
                        System.err.println("[Piso " + maestro.getIdPiso()
                                + "] conexión perdida con el maestro, reintentando...");
                        avisoCaida = true;
                    }
                    try {
                        maestro.conectar(cfg.mCubiculosAuto);
                        System.out.println("[Piso " + maestro.getIdPiso() + "] reconectado");
                        avisoCaida = false;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }

                Escena escena = FotoPiso.construir(maestro.getIdPiso(), cfg, recursos, agentes);
                ClienteMaestroTCP.EstadoControl ctrl = maestro.sincronizarControl(escena.aTexto());
                if (ctrl != null) {
                    if (ctrl.factor > 0) {
                        cfg.factor = ctrl.factor;
                    }
                    if (ctrl.detenido) {
                        System.out.println("[Piso " + maestro.getIdPiso() + "] detención solicitada por el maestro");
                        detenerPiso(cerrando, maestro, agentes, receptor, Thread.currentThread());
                        return;
                    }
                }
            }
        }, "Reporte");
        reporte.setDaemon(false);

        Runtime.getRuntime().addShutdownHook(new Thread(
                () -> detenerPiso(cerrando, maestro, agentes, receptor, reporte),
                "ShutdownPiso"));

        receptor.start();
        reporte.start();
    }

    private static void detenerPiso(AtomicBoolean cerrando, ClienteMaestroTCP maestro,
                                    List<AgentePiso> agentes, Thread receptor, Thread reporte) {
        if (!cerrando.compareAndSet(false, true)) {
            return;
        }
        maestro.cerrarDefinitivo();
        if (receptor != null && receptor != Thread.currentThread()) {
            receptor.interrupt();
        }
        if (reporte != null && reporte != Thread.currentThread()) {
            reporte.interrupt();
        }
        for (AgentePiso a : agentes) {
            Thread t = a.getHilo();
            if (t != null) {
                t.interrupt();
            }
        }
    }

    private static int estancia(ConfiguracionSimulador cfg, Random rnd) {
        int rango = Math.max(0, cfg.estanciaMax - cfg.estanciaMin);
        return cfg.estanciaMin + (rango == 0 ? 0 : rnd.nextInt(rango + 1));
    }

    // Asigna el Thread antes de exponer el agente en la lista compartida.
    private static void registrar(List<AgentePiso> agentes, AgentePiso a) {
        Thread t = new Thread(a, a.getId());
        a.setHiloPropio(t);
        agentes.add(a);
    }

    // Fábrica de agentes migrados: registro "tipo,id,fase,estancia" -> agente nuevo.
    static AgentePiso crearMigrado(String rec, RecursosPiso recursos,
                                   ConfiguracionSimulador cfg, ClienteMaestroTCP maestro) {
        if (rec == null || rec.isBlank()) {
            return null;
        }
        String[] f = rec.split(",", -1);
        if (f.length < 4) {
            return null;
        }
        try {
            AgentePiso.Fase fase = AgentePiso.Fase.valueOf(f[2].trim());
            int estancia = Integer.parseInt(f[3].trim());
            return "bike".equals(f[0].trim())
                    ? new AgenteCiclista(f[1].trim(), recursos, cfg, maestro, fase, estancia)
                    : new AgenteAuto(f[1].trim(), recursos, cfg, maestro, fase, estancia);
        } catch (IllegalArgumentException e) {
            System.err.println("[Piso " + maestro.getIdPiso() + "] registro migrado inválido: " + rec);
            return null;
        }
    }
}