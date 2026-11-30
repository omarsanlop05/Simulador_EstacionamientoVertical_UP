package cliente.agentes;

import cliente.ClienteMaestroTCP;
import cliente.RecursosPiso;
import modelo.*;

public class AgentePeaton extends AgentePiso {
    public AgentePeaton(String id, RecursosPiso recursos, ConfiguracionSimulador config,
                        ClienteMaestroTCP maestro, int estancia) {
        super(id, "Peatón", recursos, config, maestro, Fase.ENTRADA, estancia);
    }

    @Override
    public void run() {
        boolean tieneCp = false;
        try {
            // 1. Caseta peatonal (Cp -> Cp'): entra solo por el piso 1 y espera
            // afuera si el aforo a pie del piso ya está lleno
            estadoActual = EstadoBPMN.ESPERANDO_CASETA_PEATONAL;
            entrarAforo();
            pedirGlobal("CP");
            tieneCp = true;
            estadoActual = EstadoBPMN.CRUZANDO_CASETA_PEATONAL;
            dormir(config.timerCaseta / 2);
            soltarGlobal("CP");
            tieneCp = false;

            // 2. Visita a la universidad a pie por Xwalk1 y el elevador
            visitarUniversidad(recursos.cruceX1);
            salirAforo();

            estadoActual = EstadoBPMN.FINALIZADO;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (tieneCp) soltarGlobal("CP");
            salirAforo();
        }
    }
}