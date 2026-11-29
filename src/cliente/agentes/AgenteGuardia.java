package cliente.agentes;

import cliente.ClienteMaestroTCP;
import cliente.RecursosPiso;
import modelo.*;

public class AgenteGuardia extends AgentePiso {
    public AgenteGuardia(String id, RecursosPiso recursos, ConfiguracionSimulador config,
                         ClienteMaestroTCP maestro) {
        super(id, "Guardia", recursos, config, maestro, null, 0);
    }

    @Override
    public void run() {
        boolean tieneCn = false;
        boolean tieneAp = false;
        boolean tieneCu = false;
        try {
            for (int turno = 0; turno < 2; turno++) {
                // Toma cono Cn (local) y consulta cupo Ap al maestro
                estadoActual = EstadoBPMN.ELIGIENDO_PISO;
                recursos.cnConosGuardia.entrar();
                tieneCn = true;
                maestro.pedir("AP");
                tieneAp = true;

                // Bloquea cubículo Cu
                estadoActual = EstadoBPMN.COLOCANDO_CONO;
                recursos.cuCubiculosAuto.entrar();
                tieneCu = true;
                dormir(config.timerCirculacion);

                estadoActual = EstadoBPMN.MANTENIENDO_CONO;
                dormir(config.timerConoGuardia);

                // Retira cono: Cu' -> Ap' -> Cn'
                estadoActual = EstadoBPMN.RETIRANDO_CONO;
                recursos.cuCubiculosAuto.salir();
                tieneCu = false;
                maestro.soltar("AP");
                tieneAp = false;
                recursos.cnConosGuardia.salir();
                tieneCn = false;

                dormir(500);
            }
            estadoActual = EstadoBPMN.FINALIZADO;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (tieneCu) recursos.cuCubiculosAuto.salir();
            if (tieneAp) maestro.soltar("AP");
            if (tieneCn) recursos.cnConosGuardia.salir();
        }
    }
}