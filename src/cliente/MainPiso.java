package cliente;

import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

import cliente.agentes.*;
import modelo.ConfiguracionSimulador;
import modelo.Escena;
import modelo.EstadoBPMN;

// Proceso piso (cliente, sin ventanas): corre los agentes como hilos y se
// sincroniza con el maestro por TCP (recursos, migraciones y factor de velocidad).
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

        try {
            maestro.conectar(cfg.mCubiculosAuto);
        } catch (InterruptedException e) {
            return;
        }
        int piso = maestro.getIdPiso();
        System.out.println("[Piso " + piso + "] conectado");

        // Guardias: corren en todos los pisos
        for (int i = 1; i <= cfg.numGuardias; i++) {
            agentes.add(new AgenteGuardia(String.format("guard%d%02d", piso, i), recursos, cfg, maestro));
        }

        // El piso 1 es la entrada: espera a que estén conectados todos los pisos
        if (piso == 1) {
            int vistos = -1;
            try {
                while (maestro.pisos() < cfg.pisos) {
                    int n = maestro.pisos();
                    if (n != vistos) {
                        System.out.println("[Piso 1] esperando pisos: " + n + "/" + cfg.pisos);
                        vistos = n;
                    }
                    Thread.sleep(500);
                }
            } catch (InterruptedException e) {
                return;
            }
            Random rnd = new Random();
            for (int i = 1; i <= cfg.numAutos; i++) {
                agentes.add(new AgenteAuto(String.format("car%03d", i), recursos, cfg, maestro,
                        AgentePiso.Fase.ENTRADA, estancia(cfg, rnd)));
            }
            for (int i = 1; i <= cfg.numCiclistas; i++) {
                agentes.add(new AgenteCiclista(String.format("bike%03d", i), recursos, cfg, maestro,
                        AgentePiso.Fase.ENTRADA, estancia(cfg, rnd)));
            }
            for (int i = 1; i <= cfg.numPeatones; i++) {
                agentes.add(new AgentePeaton(String.format("person%03d", i), recursos, cfg, maestro,
                        estancia(cfg, rnd)));
            }
        }

        for (AgentePiso a : agentes) {
            arrancar(a);
        }

        // Receptor: vehículos que migran a este piso por la rampa
        Thread receptor = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    return;
                }
                for (String rec : maestro.recibir()) {
                    AgentePiso a = crearMigrado(rec, recursos, cfg, maestro);
                    if (a != null) {
                        agentes.add(a);
                        arrancar(a);
                        System.out.println("[Piso " + maestro.getIdPiso() + "] recibe " + a.getId()
                                + " (" + a.getFase() + ")");
                    }
                }
            }
        }, "Receptor");
        receptor.setDaemon(false);
        receptor.start();

        // Reporte: purga migrados y publica la foto del piso; recibe el factor.
        Thread reporte = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(300);
                } catch (InterruptedException e) {
                    return;
                }
                agentes.removeIf(a -> a.isMigrado()
                        && a.getEstadoThread() == Thread.State.TERMINATED);
                Escena escena = FotoPiso.construir(maestro.getIdPiso(), cfg, recursos, agentes);
                double f = maestro.sincronizar(escena.aTexto());
                if (f > 0) {
                    cfg.factor = f;
                }
            }
        }, "Reporte");
        reporte.setDaemon(false);
        reporte.start();
        // El proceso queda vivo aunque sus agentes terminen: puede recibir migrantes.
    }

    private static int estancia(ConfiguracionSimulador cfg, Random rnd) {
        return cfg.estanciaMin + rnd.nextInt(cfg.estanciaMax - cfg.estanciaMin + 1);
    }

    private static void arrancar(AgentePiso a) {
        Thread t = new Thread(a, a.getId());
        a.setHiloPropio(t);
        t.start();
    }

    // Fábrica de agentes migrados: registro "tipo,id,fase,estancia" -> agente nuevo.
    static AgentePiso crearMigrado(String rec, RecursosPiso recursos,
                                   ConfiguracionSimulador cfg, ClienteMaestroTCP maestro) {
        String[] f = rec.split(",", -1);
        if (f.length < 4) {
            return null;
        }
        AgentePiso.Fase fase = AgentePiso.Fase.valueOf(f[2]);
        int estancia = Integer.parseInt(f[3]);
        return "bike".equals(f[0])
                ? new AgenteCiclista(f[1], recursos, cfg, maestro, fase, estancia)
                : new AgenteAuto(f[1], recursos, cfg, maestro, fase, estancia);
    }
}
