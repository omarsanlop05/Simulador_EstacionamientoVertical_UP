package cliente.agentes;

import cliente.ClienteMaestroTCP;
import cliente.RecursosPiso;
import modelo.AgenteBase;
import modelo.ConfiguracionSimulador;
import modelo.CrucePeatonalMonitor;
import modelo.EstadoBPMN;

import java.util.UUID;

// Base de los agentes que corren dentro de un piso (cliente):
// usan los buffers locales del piso y consultan al maestro por TCP.
public abstract class AgentePiso extends AgenteBase {
    public enum Fase { ENTRADA, SUBIENDO, BAJANDO }

    protected final RecursosPiso recursos;
    protected final ConfiguracionSimulador config;
    protected final ClienteMaestroTCP maestro;
    protected final int estancia;
    protected volatile Fase fase;
    protected volatile boolean aPie;
    protected volatile boolean saliendo;
    protected volatile boolean migrado;
    protected boolean tieneAforo;

    public AgentePiso(String id, String tipo, RecursosPiso recursos,
                      ConfiguracionSimulador config, ClienteMaestroTCP maestro,
                      Fase fase, int estancia) {
        super(id, tipo);
        this.recursos = recursos;
        this.config = config;
        this.maestro = maestro;
        this.fase = fase;
        this.estancia = estancia;
    }

    public Fase getFase() { return fase; }
    public boolean isAPie() { return aPie; }
    public boolean isSaliendo() { return saliendo; }
    public boolean isMigrado() { return migrado; }
    public int getEstancia() { return estancia; }
    protected int piso() { return maestro.getIdPiso(); }
    protected int siguientePisoActivo() { return maestro.getTopologia().siguientePiso(piso()); }
    protected int pisoAnteriorActivo() { return maestro.getTopologia().pisoAnterior(piso()); }

    protected boolean migrarAlPisoAnterior(Fase f) throws InterruptedException {
        while (!maestro.estaDetenido()) {
            int anterior = pisoAnteriorActivo();
            if (anterior > 0 && migrar(anterior, f)) {
                return true;
            }
            dormir(100);
        }
        return false;
    }

    private final java.util.Set<String> globalesRetenidos = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public java.util.Set<String> getGlobalesRetenidos() {
        return java.util.Set.copyOf(globalesRetenidos);
    }

    protected void pedirGlobal(String clave) throws InterruptedException {
        maestro.pedir(clave);
        globalesRetenidos.add(clave);
    }

    protected boolean intentarGlobal(String clave) {
        boolean ok = maestro.intentar(clave);
        if (ok) {
            globalesRetenidos.add(clave);
        }
        return ok;
    }

    protected void soltarGlobal(String clave) {
        globalesRetenidos.remove(clave);
        maestro.soltar(clave);
    }

    // Espera en tiempo virtual por tramos: respeta pausa y cambios de velocidad en vivo.
    protected void dormir(int ms) throws InterruptedException {
        double restanteVirtual = Math.max(0, ms);
        while (restanteVirtual > 0) {
            maestro.esperarSiPausado();
            double factor = config.factor > 0.0 ? config.factor : 1.0;
            long pasoReal = Math.min(50L, Math.max(1L, Math.round(restanteVirtual / factor)));
            long inicio = System.nanoTime();
            Thread.sleep(pasoReal);
            double transcurridoRealMs = (System.nanoTime() - inicio) / 1_000_000.0;
            restanteVirtual -= transcurridoRealMs * factor;
        }
    }

    // Migra este vehículo a otro piso vía el maestro y marca el hilo local como migrado.
    protected boolean migrar(int destino, Fase f) throws InterruptedException {
        String rec = tipoCorto() + "," + id + "," + f + "," + estancia;
        for (int intento = 0; intento < 5 && !maestro.estaDetenido(); intento++) {
            if (maestro.migrar(destino, rec)) {
                System.out.println("[Piso " + piso() + "] " + id + " -> piso " + destino + " (" + f + ")");
                migrado = true;
                return true;
            }
            Thread.sleep(200);
        }
        return false;
    }

    protected String tipoCorto() {
        return "Ciclista".equals(tipo) ? "bike" : "car";
    }

    protected void entrarAforo() throws InterruptedException {
        recursos.aforoPeatones.entrar();
        tieneAforo = true;
    }

    protected void salirAforo() {
        if (tieneAforo) {
            tieneAforo = false;
            recursos.aforoPeatones.salir();
        }
    }

    protected void cruzarVehiculo() throws InterruptedException {
        estadoActual = EstadoBPMN.ESPERANDO_CRUCE;
        recursos.cruceX1.entrarAuto();
        try {
            estadoActual = EstadoBPMN.CRUZANDO_PASO_PEATONAL;
            dormir(config.timerCruce);
        } finally {
            recursos.cruceX1.salirAuto();
        }
    }

    // A pie: cruza (Xp) al elevador, espera en Ew, sube en Ec, permanece y regresa.
    // Quien llama ya tomó el aforo del piso (entrarAforo) y lo libera al terminar (salirAforo).
    protected void visitarUniversidad(CrucePeatonalMonitor x) throws InterruptedException {
        boolean tieneEw = false;
        boolean enCabina = false;
        boolean solicitudPendiente = false;
        int pisoActual = piso();
        int origen = pisoActual;
        int destino = 0;
        String viajeActivo = null;
        String prefijoViaje = UUID.randomUUID().toString();
        aPie = true;
        try {
            cruzarComoPeaton(x);
            estadoActual = EstadoBPMN.ESPERANDO_ELEVADOR;
            recursos.ewEsperaElevador.entrar();
            tieneEw = true;
            dormir(400);

            viajeActivo = prefijoViaje + ":ida";
            solicitudPendiente = true;
            estadoActual = EstadoBPMN.ESPERANDO_PUERTAS_ELEVADOR;
            esperarAbordaje(viajeActivo, origen, destino);
            solicitudPendiente = false;
            enCabina = true;
            recursos.ewEsperaElevador.salir();
            tieneEw = false;
            salirAforo();

            estadoActual = EstadoBPMN.EN_CABINA_ELEVADOR;
            esperarDescenso(viajeActivo, destino);
            enCabina = false;
            viajeActivo = null;

            estadoActual = EstadoBPMN.PERMANECIENDO_UNIVERSIDAD;
            dormir(estancia);

            origen = 0;
            destino = pisoActual;
            entrarAforo();
            viajeActivo = prefijoViaje + ":vuelta";
            solicitudPendiente = true;
            estadoActual = EstadoBPMN.ESPERANDO_PUERTAS_ELEVADOR;
            esperarAbordaje(viajeActivo, origen, destino);
            solicitudPendiente = false;
            enCabina = true;

            estadoActual = EstadoBPMN.EN_CABINA_ELEVADOR;
            esperarDescenso(viajeActivo, destino);
            enCabina = false;
            viajeActivo = null;
            cruzarComoPeaton(x);
        } finally {
            if (tieneEw) {
                recursos.ewEsperaElevador.salir();
            }
            if ((enCabina || solicitudPendiente) && viajeActivo != null) {
                maestro.cancelarElevador(viajeActivo);
            }
            aPie = false;
        }
    }

    private void esperarAbordaje(String idViaje, int origen, int destino) throws InterruptedException {
        boolean yaLlamo = false;
        while (true) {
            String respuesta = maestro.intentarSubirElevador(idViaje, origen, destino, yaLlamo);
            if ("OK".equals(respuesta)) {
                return;
            }
            if ("CANCELADO".equals(respuesta)) {
                estadoActual = EstadoBPMN.FINALIZADO;
                throw new InterruptedException("Viaje de elevador cancelado");
            }
            yaLlamo = true;
            maestro.esperarSiPausado();
            Thread.sleep(100);
        }
    }

    private void esperarDescenso(String idViaje, int destino) throws InterruptedException {
        while (true) {
            String respuesta = maestro.intentarBajarElevador(idViaje, destino);
            if ("OK".equals(respuesta)) {
                return;
            }
            if ("CANCELADO".equals(respuesta)) {
                estadoActual = EstadoBPMN.FINALIZADO;
                throw new InterruptedException("Viaje de elevador cancelado");
            }
            maestro.esperarSiPausado();
            Thread.sleep(100);
        }
    }

    
    protected void cruzarComoPeaton(CrucePeatonalMonitor x) throws InterruptedException {
        estadoActual = EstadoBPMN.ESPERANDO_CRUCE_PEATON;
        x.entrarPeaton();
        try {
            estadoActual = EstadoBPMN.CRUZANDO_CALLE_PEATON;
            dormir(config.timerCruce);
        } finally {
            x.salirPeaton();
        }
    }
}