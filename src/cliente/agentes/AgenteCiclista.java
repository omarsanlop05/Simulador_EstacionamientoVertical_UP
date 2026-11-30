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
        boolean tieneCv = false;
        boolean tieneCs = false;
        boolean tieneCb = false;
        boolean tieneQ = false;
        try {
            if (fase == Fase.ENTRADA) {
                // Caseta vehicular de entrada (compartida con autos)
                estadoActual = EstadoBPMN.ESPERANDO_CASETA_ENTRADA;
                pedirGlobal("CV");
                tieneCv = true;
                estadoActual = EstadoBPMN.CRUZANDO_CASETA_ENTRADA;
                dormir(config.timerCaseta);
                soltarGlobal("CV");
                tieneCv = false;
                fase = Fase.SUBIENDO;
            }

            if (fase == Fase.SUBIENDO) {
                // Cupo en la zona de bicis de este piso
                estadoActual = EstadoBPMN.CONSULTANDO_CUPO_TCP;
                boolean lugar = recursos.cbCubiculosBici.intentarEntrar();
                tieneCb = lugar;
                while (!lugar && !maestro.estaDetenido()) {
                    int siguiente = siguientePisoActivo();
                    if (siguiente == 0) {
                        dormir(100);
                        lugar = recursos.cbCubiculosBici.intentarEntrar();
                        tieneCb = lugar;
                        continue;
                    }
                    estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                    dormir(config.timerCirculacion);
                    cruzarAdaptativo();
                    estadoActual = EstadoBPMN.SUBIENDO_RAMPA;
                    dormir(config.timerCirculacion);
                    if (migrar(siguiente, Fase.SUBIENDO)) {
                        return;
                    }
                }
                if (!lugar) {
                    return;
                }

                // Cruza de forma adaptativa y estaciona la bici
                cruzarAdaptativo();
                estadoActual = EstadoBPMN.ESTACIONANDO_BICI;
                dormir(config.timerEstacionar);

                estadoActual = EstadoBPMN.BICICLETA_ESTACIONADA;
                entrarAforo();
                visitarUniversidad(recursos.cruceX2);
                salirAforo();

                // Retiro de la bici
                estadoActual = EstadoBPMN.SALIENDO_BICI;
                saliendo = true;
                recursos.cbCubiculosBici.salir();
                tieneCb = false;

                estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                recursos.qCallePiso.entrar();
                tieneQ = true;
                dormir(config.timerCirculacion);
            } else {
                estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                recursos.qCallePiso.entrar();
                tieneQ = true;
                dormir(config.timerCirculacion);
            }

            cruzarVehiculo();
            if (piso() == 1) {
                estadoActual = EstadoBPMN.ESPERANDO_CASETA_SALIDA;
                pedirGlobal("CS");
                tieneCs = true;
                estadoActual = EstadoBPMN.CRUZANDO_CASETA_SALIDA;
                dormir(config.timerCaseta);
                soltarGlobal("CS");
                tieneCs = false;
                recursos.qCallePiso.salir();
                tieneQ = false;
                estadoActual = EstadoBPMN.FINALIZADO;
            } else {
                estadoActual = EstadoBPMN.BAJANDO_RAMPA;
                dormir(config.timerCirculacion);
                recursos.qCallePiso.salir();
                tieneQ = false;
                migrarAlPisoAnterior(Fase.BAJANDO);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (tieneCb) recursos.cbCubiculosBici.salir();
            if (tieneQ) recursos.qCallePiso.salir();
            salirAforo();
            if (tieneCv) soltarGlobal("CV");
            if (tieneCs) soltarGlobal("CS");
        }
    }

    // Elige en tiempo real cómo cruzar: como peatón si la vía peatonal está
    // abierta; si no, toma la calle Q y cruza como vehículo.
    private void cruzarAdaptativo() throws InterruptedException {
        if (recursos.cruceX1.intentarEntrarPeaton()) {
            try {
                estadoActual = EstadoBPMN.CRUZANDO_COMO_PEATON;
                dormir(config.timerCruce);
            } finally {
                recursos.cruceX1.salirPeaton();
            }
            return;
        }

        recursos.qCallePiso.entrar();
        try {
            boolean enCruce = false;
            try {
                if (recursos.cruceX1.intentarEntrarAuto()) {
                    enCruce = true;
                    estadoActual = EstadoBPMN.CRUZANDO_COMO_VEHICULO;
                } else {
                    estadoActual = EstadoBPMN.ESPERANDO_CRUCE;
                    recursos.cruceX1.entrarAuto();
                    enCruce = true;
                    estadoActual = EstadoBPMN.CRUZANDO_COMO_VEHICULO;
                }
                dormir(config.timerCruce);
            } finally {
                if (enCruce) {
                    recursos.cruceX1.salirAuto();
                }
            }
        } finally {
            recursos.qCallePiso.salir();
        }
    }
}