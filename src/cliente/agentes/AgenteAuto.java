package cliente.agentes;

import cliente.ClienteMaestroTCP;
import cliente.RecursosPiso;
import modelo.*;

public class AgenteAuto extends AgentePiso {
    public AgenteAuto(String id, RecursosPiso recursos, ConfiguracionSimulador config,
                      ClienteMaestroTCP maestro, Fase fase, int estancia) {
        super(id, "Auto", recursos, config, maestro, fase, estancia);
    }

    @Override
    public void run() {
        boolean tieneCv = false;
        boolean tieneCs = false;
        boolean tieneAp = false;
        boolean tieneQ = false;
        boolean tieneCu = false;
        boolean tieneMz = false;
        try {
            if (fase == Fase.ENTRADA) {
                // Caseta entrada (Cv -> Cv'): recurso del maestro, solo en el piso 1
                estadoActual = EstadoBPMN.ESPERANDO_CASETA_ENTRADA;
                maestro.pedir("CV");
                tieneCv = true;
                estadoActual = EstadoBPMN.CRUZANDO_CASETA_ENTRADA;
                dormir(config.timerCaseta);
                maestro.soltar("CV");
                tieneCv = false;
                fase = Fase.SUBIENDO;
            }

            if (fase == Fase.SUBIENDO) {
                // Consultar admisión del piso al maestro (Ap)
                estadoActual = EstadoBPMN.CONSULTANDO_CUPO_TCP;
                boolean cupo = maestro.intentar("AP");
                if (cupo) {
                    tieneAp = true;
                }
                if (!cupo && piso() < pisos()) {
                    // Sin cupo aquí: cruza el piso y sube por la rampa
                    estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                    recursos.qCallePiso.entrar();
                    tieneQ = true;
                    dormir(config.timerCirculacion);
                    cruzarVehiculo();
                    estadoActual = EstadoBPMN.SUBIENDO_RAMPA;
                    dormir(config.timerCirculacion);
                    recursos.qCallePiso.salir();
                    tieneQ = false;
                    migrar(piso() + 1, Fase.SUBIENDO);
                    return;
                }
                if (!cupo) {
                    maestro.pedir("AP"); // último piso: espera sin retener Q
                    tieneAp = true;
                }

                estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                recursos.qCallePiso.entrar();
                tieneQ = true;
                dormir(config.timerCirculacion);
                cruzarVehiculo();

                // Reservar cubículo Cu y maniobrar en Mz
                estadoActual = EstadoBPMN.MANIOBRANDO_CUBICULO;
                recursos.cuCubiculosAuto.entrar();
                tieneCu = true;
                recursos.mzZonaManiobra.entrar();
                tieneMz = true;
                dormir(config.timerEstacionar);
                recursos.mzZonaManiobra.salir(); // Mz'
                tieneMz = false;
                recursos.qCallePiso.salir();     // Q'
                tieneQ = false;

                // Estacionado: baja del auto, toma aforo y visita la universidad
                estadoActual = EstadoBPMN.ESTACIONADO_EN_CUBICULO;
                entrarAforo(); // espera en el auto si el piso está lleno
                visitarUniversidad(recursos.cruceX2);
                salirAforo();

                // Retiro: tomar Q y Mz (orden Q -> Mz), liberar Cu' y Mz', notificar Ap'
                estadoActual = EstadoBPMN.SALIENDO_CUBICULO;
                saliendo = true;
                recursos.qCallePiso.entrar();
                tieneQ = true;
                recursos.mzZonaManiobra.entrar();
                tieneMz = true;
                dormir(config.timerEstacionar);
                recursos.cuCubiculosAuto.salir(); // Cu'
                tieneCu = false;
                recursos.mzZonaManiobra.salir();  // Mz'
                tieneMz = false;
                maestro.soltar("AP");             // Ap'
                tieneAp = false;
            } else {
                // BAJANDO: llegó por la rampa desde el piso superior
                estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                recursos.qCallePiso.entrar();
                tieneQ = true;
                dormir(config.timerCirculacion);
            }

            cruzarVehiculo();
            if (piso() == 1) {
                // Caseta de salida Cs -> Cs' -> Q'
                estadoActual = EstadoBPMN.ESPERANDO_CASETA_SALIDA;
                maestro.pedir("CS");
                tieneCs = true;
                estadoActual = EstadoBPMN.CRUZANDO_CASETA_SALIDA;
                dormir(config.timerCaseta);
                maestro.soltar("CS");
                tieneCs = false;
                recursos.qCallePiso.salir();
                tieneQ = false;
                estadoActual = EstadoBPMN.FINALIZADO;
            } else {
                estadoActual = EstadoBPMN.BAJANDO_RAMPA;
                dormir(config.timerCirculacion);
                recursos.qCallePiso.salir();
                tieneQ = false;
                migrar(piso() - 1, Fase.BAJANDO);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (tieneMz) recursos.mzZonaManiobra.salir();
            if (tieneCu) recursos.cuCubiculosAuto.salir();
            if (tieneQ) recursos.qCallePiso.salir();
            salirAforo();
            if (tieneCv) maestro.soltar("CV");
            if (tieneCs) maestro.soltar("CS");
            if (tieneAp) maestro.soltar("AP");
        }
    }
}