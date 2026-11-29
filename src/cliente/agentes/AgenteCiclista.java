package cliente.agentes;

import cliente.ClienteMaestroTCP;
import cliente.RecursosPiso;
import modelo.*;

public class AgenteCiclista extends AgentePiso {

    public AgenteCiclista(String id, RecursosPiso recursos, ConfiguracionSimulador config,
                          ClienteMaestroTCP maestro, Fase fase, int estancia) {
        super(id, "Ciclista", recursos, config, maestro, fase, estancia);
    }

    @Override
    public void run() {
        try {
            if (fase == Fase.ENTRADA) {
                // Caseta vehicular de entrada (compartida con autos)
                estadoActual = EstadoBPMN.ESPERANDO_CASETA_ENTRADA;
                maestro.pedir("CV");
                estadoActual = EstadoBPMN.CRUZANDO_CASETA_ENTRADA;
                dormir(config.timerCaseta);
                maestro.soltar("CV");
                fase = Fase.SUBIENDO;
            }

            if (fase == Fase.SUBIENDO) {
                // Cupo en la zona de bicis de este piso
                estadoActual = EstadoBPMN.CONSULTANDO_CUPO_TCP;
                boolean lugar = recursos.cbCubiculosBici.intentarEntrar();
                if (!lugar && piso() < pisos()) {
                    estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                    recursos.qCallePiso.entrar();
                    dormir(config.timerCirculacion);
                    cruzarVehiculo();
                    estadoActual = EstadoBPMN.SUBIENDO_RAMPA;
                    dormir(config.timerCirculacion);
                    recursos.qCallePiso.salir();
                    migrar(piso() + 1, Fase.SUBIENDO);
                    return;
                }
                if (!lugar) {
                    recursos.cbCubiculosBici.entrar(); // último piso: espera lugar
                }

                // Cruza de forma adaptativa y estaciona la bici
                cruzarAdaptativo();
                estadoActual = EstadoBPMN.ESTACIONANDO_BICI;
                dormir(config.timerEstacionar);

                estadoActual = EstadoBPMN.BICICLETA_ESTACIONADA;
                recursos.aforoPeatones.entrar();
                visitarUniversidad(recursos.cruceX2);
                recursos.aforoPeatones.salir();

                // Retiro de la bici
                estadoActual = EstadoBPMN.SALIENDO_BICI;
                saliendo = true;
                recursos.cbCubiculosBici.salir();

                estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                recursos.qCallePiso.entrar();
                dormir(config.timerCirculacion);
            } else {
                estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                recursos.qCallePiso.entrar();
                dormir(config.timerCirculacion);
            }

            cruzarVehiculo();
            if (piso() == 1) {
                estadoActual = EstadoBPMN.ESPERANDO_CASETA_SALIDA;
                maestro.pedir("CS");
                estadoActual = EstadoBPMN.CRUZANDO_CASETA_SALIDA;
                dormir(config.timerCaseta);
                maestro.soltar("CS");
                recursos.qCallePiso.salir();
                estadoActual = EstadoBPMN.FINALIZADO;
            } else {
                estadoActual = EstadoBPMN.BAJANDO_RAMPA;
                dormir(config.timerCirculacion);
                recursos.qCallePiso.salir();
                migrar(piso() - 1, Fase.BAJANDO);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // Elige en tiempo real cómo cruzar: como peatón si la vía peatonal está
    // abierta; si no, toma la calle Q y cruza como vehículo.
    private void cruzarAdaptativo() throws InterruptedException {
        if (recursos.cruceX1.intentarEntrarPeaton()) {
            estadoActual = EstadoBPMN.CRUZANDO_COMO_PEATON;
            dormir(config.timerCruce);
            recursos.cruceX1.salirPeaton();
            return;
        }

        recursos.qCallePiso.entrar();
        try {
            if (recursos.cruceX1.intentarEntrarAuto()) {
                estadoActual = EstadoBPMN.CRUZANDO_COMO_VEHICULO;
            } else {
                estadoActual = EstadoBPMN.ESPERANDO_CRUCE;
                recursos.cruceX1.entrarAuto();
                estadoActual = EstadoBPMN.CRUZANDO_COMO_VEHICULO;
            }
            dormir(config.timerCruce);
            recursos.cruceX1.salirAuto();
        } finally {
            recursos.qCallePiso.salir();
        }
    }
}
