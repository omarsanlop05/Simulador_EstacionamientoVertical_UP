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
                pedirGlobal("CV");
                tieneCv = true;
                estadoActual = EstadoBPMN.CRUZANDO_CASETA_ENTRADA;
                dormir(config.timerCaseta);
                soltarGlobal("CV");
                tieneCv = false;
                fase = Fase.SUBIENDO;
            }

            if (fase == Fase.SUBIENDO) {
                while (true) {
                    if (maestro.estaDetenido()) {
                        return;
                    }
                    saliendo = false;
                    estadoActual = EstadoBPMN.CONSULTANDO_CUPO_TCP;
                    boolean cupo = intentarGlobal("AP");
                    tieneAp = cupo;
                    while (!cupo && !maestro.estaDetenido()) {
                        int siguiente = siguientePisoActivo();
                        if (siguiente == 0) {
                            dormir(100);
                            cupo = intentarGlobal("AP");
                            tieneAp = cupo;
                            continue;
                        }
                        estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                        recursos.qCallePiso.entrar();
                        tieneQ = true;
                        dormir(config.timerCirculacion);
                        cruzarVehiculo();
                        estadoActual = EstadoBPMN.SUBIENDO_RAMPA;
                        dormir(config.timerCirculacion);
                        recursos.qCallePiso.salir();
                        tieneQ = false;
                        if (migrar(siguiente, Fase.SUBIENDO)) {
                            return;
                        }
                        cupo = intentarGlobal("AP");
                        tieneAp = cupo;
                    }
                    if (!cupo) {
                        return;
                    }

                    estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                    recursos.qCallePiso.entrar();
                    tieneQ = true;
                    dormir(config.timerCirculacion);
                    cruzarVehiculo();

                    estadoActual = EstadoBPMN.MANIOBRANDO_CUBICULO;
                    recursos.cuCubiculosAuto.entrar();
                    tieneCu = true;
                    recursos.mzZonaManiobra.entrar();
                    tieneMz = true;
                    dormir(config.timerEstacionar);
                    recursos.mzZonaManiobra.salir();
                    tieneMz = false;
                    recursos.qCallePiso.salir();
                    tieneQ = false;

                    estadoActual = EstadoBPMN.ESTACIONADO_EN_CUBICULO;
                    boolean aforoDisponible = recursos.aforoPeatones.intentarEntrar();
                    while (!aforoDisponible && !maestro.estaDetenido()) {
                        int siguiente = siguientePisoActivo();
                        if (siguiente == 0) {
                            dormir(100);
                            aforoDisponible = recursos.aforoPeatones.intentarEntrar();
                            continue;
                        }

                        estadoActual = EstadoBPMN.SALIENDO_CUBICULO;
                        saliendo = true;
                        recursos.qCallePiso.entrar();
                        tieneQ = true;
                        recursos.mzZonaManiobra.entrar();
                        tieneMz = true;
                        dormir(config.timerEstacionar);
                        recursos.cuCubiculosAuto.salir();
                        tieneCu = false;
                        recursos.mzZonaManiobra.salir();
                        tieneMz = false;
                        soltarGlobal("AP");
                        tieneAp = false;

                        estadoActual = EstadoBPMN.CIRCULANDO_CALLE;
                        dormir(config.timerCirculacion);
                        cruzarVehiculo();
                        estadoActual = EstadoBPMN.SUBIENDO_RAMPA;
                        dormir(config.timerCirculacion);
                        recursos.qCallePiso.salir();
                        tieneQ = false;
                        if (migrar(siguiente, Fase.SUBIENDO)) {
                            return;
                        }
                        break;
                    }
                    if (!aforoDisponible) {
                        if (maestro.estaDetenido()) {
                            return;
                        }
                        continue;
                    }

                    tieneAforo = true;
                    visitarUniversidad(recursos.cruceX2);
                    salirAforo();
                    estadoActual = EstadoBPMN.SALIENDO_CUBICULO;
                    saliendo = true;
                    recursos.qCallePiso.entrar();
                    tieneQ = true;
                    recursos.mzZonaManiobra.entrar();
                    tieneMz = true;
                    dormir(config.timerEstacionar);
                    recursos.cuCubiculosAuto.salir();
                    tieneCu = false;
                    recursos.mzZonaManiobra.salir();
                    tieneMz = false;
                    soltarGlobal("AP");
                    tieneAp = false;
                    break;
                }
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
            if (tieneMz) recursos.mzZonaManiobra.salir();
            if (tieneCu) recursos.cuCubiculosAuto.salir();
            if (tieneQ) recursos.qCallePiso.salir();
            salirAforo();
            if (tieneCv) soltarGlobal("CV");
            if (tieneCs) soltarGlobal("CS");
            if (tieneAp) soltarGlobal("AP");
        }
    }
}