package cliente;

import java.util.ArrayList;
import java.util.List;

import cliente.agentes.AgenteGuardia;
import cliente.agentes.AgentePiso;
import cliente.agentes.AgentePeaton;
import modelo.ConfiguracionSimulador;
import modelo.Escena;
import modelo.EstadoBPMN;

// Construye la escena (foto) del piso: posición destino, forma, ubicación y
// retenciones de cada agente, para que el maestro la dibuje sin conocer hilos.
public class FotoPiso {

    public static Escena construir(int piso, ConfiguracionSimulador cfg,
                                   RecursosPiso r, List<AgentePiso> lista) {
        Escena e = new Escena();
        e.piso = piso;
        e.pisos = cfg.pisos;
        e.mCu = cfg.mCubiculosAuto; e.mCb = cfg.mCubiculosBici;
        e.mEw = cfg.mEsperaElevador; e.mCn = cfg.mConos;
        e.qOcup = r.qCallePiso.getOcupados(); e.qCap = r.qCallePiso.getCapacidadM();
        e.aforoOcup = r.aforoPeatones.getOcupados(); e.aforoCap = r.aforoPeatones.getCapacidadM();
        e.x1p = r.cruceX1.getPeatonesCruzando(); e.x1a = r.cruceX1.getAutosCruzando();
        e.x1w = r.cruceX1.getEsperandoTotal();
        e.x2p = r.cruceX2.getPeatonesCruzando(); e.x2a = r.cruceX2.getAutosCruzando();
        e.x2w = r.cruceX2.getEsperandoTotal();
        e.ewEsp = r.ewEsperaElevador.getEsperando();
        e.mzEsp = r.mzZonaManiobra.getEsperando();
        e.ewOcup = r.ewEsperaElevador.getOcupados();
        e.mzOcup = r.mzZonaManiobra.getOcupados();
        e.cnOcup = r.cnConosGuardia.getOcupados();
        e.cnCap = r.cnConosGuardia.getCapacidadM();

        // Índices de filas/cruces (orden de la lista de agentes).
        int iEntrada = 0, iSalida = 0, iPeatones = 0, iX1 = 0, iX2 = 0, iFilaEw = 0, iCabina = 0, iManiobra = 0;
        for (AgentePiso ag : lista) {
            if (ag.isMigrado()) {
                continue; // este hilo ya terminó: el agente vive en otro piso
            }
            Thread hilo = ag.getHilo();
            Escena.Ag a = new Escena.Ag();
            a.id = ag.getId();
            a.tipo = ag.getTipo();
            a.hilo = hilo != null ? ag.getEstadoThread().name() : Thread.State.NEW.name();
            EstadoBPMN est = ag.getEstadoActual();
            if (est == null) {
                est = EstadoBPMN.LLEGADA;
            }
            a.estado = est.name();
            a.estanciaMs = ag.getEstancia();
            a.fase = ag.getFase() == null ? "" : ag.getFase().name();
            a.saliendo = ag.isSaliendo();

            if (hilo != null) {
                a.cu = r.cuCubiculosAuto.lugarDe(hilo);
                a.cb = r.cbCubiculosBici.lugarDe(hilo);
                a.ew = r.ewEsperaElevador.lugarDe(hilo);
                a.cn = r.cnConosGuardia.lugarDe(hilo);
                a.q = r.qCallePiso.lugarDe(hilo);
                a.mz = r.mzZonaManiobra.lugarDe(hilo);
            } else {
                a.cu = -1; a.cb = -1; a.ew = -1; a.cn = -1; a.q = -1; a.mz = -1;
            }

            boolean peat = ag instanceof AgentePeaton;
            boolean bajando = ag.getFase() == AgentePiso.Fase.BAJANDO;

            if (a.cu >= 0) { int[] c = Escena.cajon(e.mCu, a.cu); a.vx = c[0] + c[2] / 2.0; a.vy = c[1] + c[3] / 2.0; }
            else if (a.cb >= 0) { int[] c = Escena.posCb(a.cb); a.vx = c[0]; a.vy = c[1]; }

            switch (est) {
                case LLEGADA, ESPERANDO_CASETA_ENTRADA, CRUZANDO_CASETA_ENTRADA, CONSULTANDO_CUPO_TCP -> {
                    a.x = 80; a.y = 230 + iEntrada++ * 22; a.forma = "V"; a.ubicacion = "Afuera (entrada)";
                }
                case ESPERANDO_CASETA_PEATONAL -> {
                    a.x = 55; a.y = 40 + iPeatones++ * 18; a.forma = "P"; a.ubicacion = "Afuera (fila peatones)";
                }
                case ESPERANDO_CASETA_SALIDA, CRUZANDO_CASETA_SALIDA -> {
                    a.x = 30; a.y = 230 + iSalida++ * 22; a.forma = "V"; a.ubicacion = "Afuera (salida)";
                }
                case CIRCULANDO_CALLE -> {
                    if (bajando) { a.x = 900; a.y = Escena.CARRIL_CY; }
                    else if (a.q >= 0) { int[] p = Escena.posQ(a.q); a.x = p[0]; a.y = p[1]; }
                    else { a.x = 80; a.y = 230 + iEntrada++ * 22; a.ubicacion = "Afuera (entrada)"; }
                    a.forma = "V";
                    if (a.ubicacion == null || a.ubicacion.isEmpty()) { a.ubicacion = "Calle Q"; }
                }
                case SUBIENDO_RAMPA -> {
                    a.x = 960; a.y = Escena.CARRIL_CY; a.forma = "V"; a.ubicacion = "Rampa ↑";
                }
                case BAJANDO_RAMPA -> {
                    a.x = 130; a.y = Escena.CARRIL_CY; a.forma = "V"; a.ubicacion = "Rampa ↓";
                }
                case ESPERANDO_CRUCE -> {
                    if (ag.isSaliendo() || bajando || a.q < 0) { a.x = 290; a.y = Escena.CARRIL_CY; }
                    else { int[] p = Escena.posQ(a.q); a.x = p[0]; a.y = p[1]; }
                    a.forma = "V"; a.ubicacion = "Xwalk1";
                }
                case CRUZANDO_CASETA_PEATONAL -> {
                    a.x = 95;
                    a.y = 55;
                    a.forma = "P";
                    a.ubicacion = "Caseta peatonal (Cp)";
                }
                case ESPERANDO_CRUCE_PEATON -> {
                    int cx = (peat ? Escena.X1_X : Escena.X2_X) + Escena.XW / 2;
                    a.x = cx;
                    a.y = 145; // banqueta justo antes del paso peatonal
                    a.forma = "P";
                    a.ubicacion = peat ? "Espera Xwalk1" : "Espera Xwalk2";
                }
                case ESPERANDO_PUERTAS_ELEVADOR -> {
                    a.x = 868;
                    a.y = 380; // justo frente a la puerta de la cabina (880, 320)
                    a.forma = "P";
                    a.ubicacion = "Puertas elevador";
                }
                case CRUZANDO_PASO_PEATONAL, CRUZANDO_COMO_VEHICULO -> {
                    a.x = Escena.X1_X + Escena.XW / 2.0; a.y = Escena.CARRIL_CY;
                    a.forma = "V"; a.ubicacion = "Xwalk1";
                }
                case CRUZANDO_COMO_PEATON -> {
                    a.x = Escena.X1_X + Escena.XW / 2.0; a.y = 175 + (iX1++ % 5) * 25;
                    a.forma = "P"; a.ubicacion = "Xwalk1";
                }
                case CRUZANDO_CALLE_PEATON -> {
                    boolean enX1 = peat;
                    int cx = (enX1 ? Escena.X1_X : Escena.X2_X) + Escena.XW / 2;
                    a.x = cx; a.y = 175 + ((enX1 ? iX1++ : iX2++) % 5) * 25;
                    a.forma = "P"; a.ubicacion = enX1 ? "Xwalk1" : "Xwalk2";
                }
                case MANIOBRANDO_CUBICULO -> {
                    if (a.cu >= 0) { a.x = a.vx; a.y = a.vy; a.ubicacion = "Cubículo #" + (a.cu + 1); }
                    else { a.x = 300 + iManiobra++ * 30; a.y = Escena.CARRIL_CY; a.ubicacion = "Calle Q"; }
                    a.forma = "V";
                }
                case ESTACIONADO_EN_CUBICULO -> {
                    a.x = a.vx; a.y = a.vy; a.forma = "V";
                    a.ubicacion = a.cu >= 0 ? "Cubículo #" + (a.cu + 1) : "Cubículo";
                }
                case SALIENDO_CUBICULO -> {
                    if (a.mz >= 0 && a.cu >= 0) {
                        int[] m = Escena.rectMz(e.mCu, a.cu);
                        a.x = m[0] + m[2] / 2.0; a.y = m[1] + m[3] / 2.0; a.ubicacion = "Maneuvering";
                    } else if (a.cu >= 0) { a.x = a.vx; a.y = a.vy; a.ubicacion = "Cubículo #" + (a.cu + 1); }
                    else { a.x = 290; a.y = Escena.CARRIL_CY; a.ubicacion = "Calle Q"; }
                    a.forma = "V";
                }
                case ESTACIONANDO_BICI -> {
                    if (a.cb >= 0) { a.x = a.vx; a.y = a.vy; a.ubicacion = "Bici #" + (a.cb + 1); }
                    else { a.x = 290; a.y = Escena.CARRIL_CY; a.ubicacion = "Calle Q"; }
                    a.forma = "V";
                }
                case BICICLETA_ESTACIONADA, SALIENDO_BICI -> {
                    if (a.cb >= 0) { a.x = a.vx; a.y = a.vy; a.ubicacion = "Bici #" + (a.cb + 1); }
                    else { a.x = 290; a.y = Escena.CARRIL_CY; a.ubicacion = "Calle Q"; }
                    a.forma = "V";
                }
                case ESPERANDO_ELEVADOR -> {
                    if (a.ew >= 0) { int[] p = Escena.posEw(a.ew); a.x = p[0]; a.y = p[1]; a.ubicacion = "QueueElevator #" + (a.ew + 1); }
                    else { a.x = 670 - iFilaEw++ * 20; a.y = 480; a.ubicacion = "Fila elevador"; }
                    a.forma = "P";
                }
                case EN_CABINA_ELEVADOR -> {
                    int[] p = Escena.posCabina(iCabina++); a.x = p[0]; a.y = p[1];
                    a.forma = "P"; a.ubicacion = "Cabina";
                }
                case PERMANECIENDO_UNIVERSIDAD -> { a.forma = "-"; a.ubicacion = "Universidad"; }
                case FINALIZADO -> { a.forma = "-"; a.ubicacion = "Terminado"; }
                default -> { // guardia
                    if (ag instanceof AgenteGuardia) {
                        int g = indiceGuardia(lista, ag);
                        if ((est == EstadoBPMN.COLOCANDO_CONO || est == EstadoBPMN.MANTENIENDO_CONO) && a.cu >= 0) {
                            int[] c = Escena.cajon(e.mCu, a.cu);
                            a.x = c[0] + c[2] / 2.0; a.y = a.cu < Escena.filasCu(e.mCu) ? 150 : 310;
                        } else {
                            int[] p = Escena.posGuardia(g); a.x = p[0]; a.y = p[1];
                        }
                        a.forma = "G"; a.ubicacion = "Puesto";
                    }
                }
            }
            a.retiene = retiene(a, r, ag, hilo, est);
            e.agentes.add(a);
        }
        return e;
    }

    private static int indiceGuardia(List<AgentePiso> lista, AgentePiso ag) {
        int g = 0;
        for (AgentePiso x : lista) {
            if (x == ag) return g;
            if (x instanceof AgenteGuardia) g++;
        }
        return g;
    }

    private static String retiene(Escena.Ag a, RecursosPiso r, AgentePiso ag, Thread hilo, EstadoBPMN est) {
        List<String> h = new ArrayList<>();
        if (a.q >= 0) h.add("Q#" + (a.q + 1));
        if (a.cu >= 0) h.add("Cu#" + (a.cu + 1));
        if (a.cb >= 0) h.add("Cb#" + (a.cb + 1));
        if (a.mz >= 0) h.add("Mz");
        if (a.ew >= 0) h.add("Ew#" + (a.ew + 1));
        if (a.cn >= 0) h.add("Cn#" + (a.cn + 1));
        if (hilo != null && r.aforoPeatones.lugarDe(hilo) >= 0) h.add("Aforo");
        switch (est) {
            case CRUZANDO_PASO_PEATONAL, CRUZANDO_COMO_VEHICULO, CRUZANDO_COMO_PEATON -> h.add("Xwalk1");
            case CRUZANDO_CALLE_PEATON -> h.add(ag instanceof AgentePeaton ? "Xwalk1" : "Xwalk2");
            case EN_CABINA_ELEVADOR -> h.add("Ec");
            default -> { }
        }
        for (String g : ag.getGlobalesRetenidos()) {
            if (!h.contains(g)) {
                h.add(g);
            }
        }
        return String.join(", ", h);
    }
}