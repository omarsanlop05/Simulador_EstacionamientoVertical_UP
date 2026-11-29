package cliente.agentes;

import cliente.ClienteMaestroTCP;
import cliente.RecursosPiso;
import modelo.AgenteBase;
import modelo.ConfiguracionSimulador;
import modelo.CrucePeatonalMonitor;
import modelo.EstadoBPMN;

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
    protected int pisos() { return config.pisos; }

    // Espera escalada por el factor de velocidad que publica el maestro.
    protected void dormir(int ms) throws InterruptedException {
        Thread.sleep(Math.max(1, Math.round(ms / config.factor)));
    }

    // Migra este vehículo a otro piso vía el maestro y termina el hilo local.
    protected void migrar(int destino, Fase f) {
        maestro.migrar(destino, tipoCorto() + "," + id + "," + f + "," + estancia);
        System.out.println("[Piso " + piso() + "] " + id + " -> piso " + destino + " (" + f + ")");
        migrado = true;
    }

    protected String tipoCorto() {
        return "Ciclista".equals(tipo) ? "bike" : "car";
    }

    protected void cruzarVehiculo() throws InterruptedException {
        estadoActual = EstadoBPMN.ESPERANDO_CRUCE;
        recursos.cruceX1.entrarAuto();
        estadoActual = EstadoBPMN.CRUZANDO_PASO_PEATONAL;
        dormir(config.timerCruce);
        recursos.cruceX1.salirAuto();
    }

    // A pie: cruza (Xp) al elevador, espera en Ew, sube en Ec, permanece y regresa.
    // Quien llama ya tomó el aforo del piso y lo libera al terminar.
    protected void visitarUniversidad(CrucePeatonalMonitor x) throws InterruptedException {
        aPie = true;
        cruzarComoPeaton(x);
        estadoActual = EstadoBPMN.ESPERANDO_ELEVADOR;
        recursos.ewEsperaElevador.entrar();
        dormir(400);
        maestro.pedir("EC");
        recursos.ewEsperaElevador.salir();
        recursos.aforoPeatones.salir();          // sale del piso en la cabina
        estadoActual = EstadoBPMN.EN_CABINA_ELEVADOR;
        dormir(config.tElevador);
        maestro.soltar("EC");
        estadoActual = EstadoBPMN.PERMANECIENDO_UNIVERSIDAD;
        dormir(estancia);
        recursos.aforoPeatones.entrar();         // espera arriba si el piso está lleno
        maestro.pedir("EC");
        estadoActual = EstadoBPMN.EN_CABINA_ELEVADOR;
        dormir(config.tElevador);
        maestro.soltar("EC");
        cruzarComoPeaton(x);
        aPie = false;
    }

    private void cruzarComoPeaton(CrucePeatonalMonitor x) throws InterruptedException {
        estadoActual = EstadoBPMN.CRUZANDO_CALLE_PEATON;
        x.entrarPeaton();
        dormir(config.timerCruce);
        x.salirPeaton();
    }
}
