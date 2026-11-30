package servidor;

import modelo.BufferGenerico;
import modelo.ConfiguracionSimulador;
import modelo.Escena;
import modelo.Topologia;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.atomic.AtomicInteger;

// Recursos globales del estacionamiento, administrados por el sistema maestro:
// casetas de acceso, cabina del elevador, cupo de admisión (Ap) por piso y control global.
public class RecursosMaestro {
    private static final int MAX_BITACORA = 200;
    private static final DateTimeFormatter HORA_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    public final BufferGenerico cvCasetaEntrada;
    public final BufferGenerico csCasetaSalida;
    public final BufferGenerico cpCasetaPeatonal;
    public final BufferGenerico ecCabinaElevador;
    public final ControladorElevador elevador;

    private final ConfiguracionSimulador cfg;
    private volatile String rutaConf;

    private final Map<Integer, BufferGenerico> cupoPorPiso = new ConcurrentHashMap<>();
    private final AtomicInteger contadorPisos = new AtomicInteger();
    private final ConcurrentSkipListSet<Integer> pisosActivos = new ConcurrentSkipListSet<>();
    private final Map<Integer, Integer> capacidadApPorPiso = new ConcurrentHashMap<>();
    private final Object lockTopologia = new Object();
    private long versionTopologia;
    private final Map<Integer, Escena> escenas = new ConcurrentSkipListMap<>();
    private final Map<Integer, ConcurrentLinkedQueue<String>> migraciones = new ConcurrentHashMap<>();
    private final Deque<String> bitacora = new ConcurrentLinkedDeque<>();
    private final AtomicInteger versionBitacora = new AtomicInteger();

    private final Map<String, String> enTransito = new ConcurrentHashMap<>();

    // Velocidad efectiva y control global de la simulación.
    public volatile double velocidad;
    public volatile boolean turbo;
    public volatile boolean pausado;

    public RecursosMaestro(ConfiguracionSimulador cfg) {
        this(cfg, null);
    }

    public RecursosMaestro(ConfiguracionSimulador cfg, String rutaConf) {
        this.cfg = cfg;
        this.rutaConf = rutaConf;
        cvCasetaEntrada = new BufferGenerico("Cv (Caseta Entrada)", 1);
        csCasetaSalida = new BufferGenerico("Cs (Caseta Salida)", 1);
        cpCasetaPeatonal = new BufferGenerico("Cp (Caseta Peatonal)", 1);
        ecCabinaElevador = new BufferGenerico("Ec (Cabina Elevador)", cfg.mCabinaElevador);
        this.elevador = new ControladorElevador(this, cfg);
        Thread hiloElev = new Thread(this.elevador, "Controlador-Elevador");
        hiloElev.setDaemon(true);
        hiloElev.start();
        velocidad = cfg.velocidad;
        registrarEvento("Maestro inicializado (Ec=" + cfg.mCabinaElevador + ", vel=x" + velocidad + ")");
    }

    public ConfiguracionSimulador getConfiguracion() {
        return cfg;
    }

    public String getRutaConf() {
        return rutaConf;
    }

    public void setRutaConf(String rutaConf) {
        this.rutaConf = rutaConf;
    }

    public double factor() {
        return velocidad * (turbo ? 4 : 1);
    }

    public boolean isPausado() {
        return pausado;
    }

    public void setPausado(boolean pausado) {
        if (this.pausado != pausado) {
            this.pausado = pausado;
            registrarEvento(pausado ? "Simulación en pausa (control maestro)" : "Simulación reanudada");
        }
    }

    public void alternarPausa() {
        setPausado(!pausado);
    }

    public void registrarEvento(String mensaje) {
        String entrada = "[" + LocalTime.now().format(HORA_FMT) + "] " + mensaje;
        bitacora.addFirst(entrada);
        while (bitacora.size() > MAX_BITACORA) {
            bitacora.pollLast();
        }
        versionBitacora.incrementAndGet();
    }

    public int getVersionBitacora() {
        return versionBitacora.get();
    }

    public List<String> getBitacora() {
        return new ArrayList<>(bitacora);
    }

    public int registrarPiso(int mCubiculosAuto) {
        int id;
        synchronized (lockTopologia) {
            if (contadorPisos.get() >= cfg.pisos) {
                throw new IllegalStateException("límite de pisos configurado alcanzado");
            }
            id = contadorPisos.incrementAndGet();
            capacidadApPorPiso.put(id, mCubiculosAuto);
            cupoPorPiso.put(id, new BufferGenerico("Ap (Cupo Autos Piso-" + id + ")", mCubiculosAuto));
            pisosActivos.add(id);
            versionTopologia++;
        }
        registrarEvento("Piso " + id + " conectado (cupo Ap=" + mCubiculosAuto + ")");
        return id;
    }

    public boolean reconectarPiso(int piso) {
        synchronized (lockTopologia) {
            Integer capacidad = capacidadApPorPiso.get(piso);
            if (capacidad == null || pisosActivos.contains(piso)) {
                return false;
            }
            cupoPorPiso.put(piso, new BufferGenerico("Ap (Cupo Autos Piso-" + piso + ")", capacidad));
            pisosActivos.add(piso);
            versionTopologia++;
        }
        registrarEvento("Piso " + piso + " reconectado");
        return true;
    }

    public void desconectarPiso(int piso) {
        synchronized (lockTopologia) {
            if (!pisosActivos.remove(piso)) {
                return;
            }
            escenas.remove(piso);
            ConcurrentLinkedQueue<String> cola = migraciones.remove(piso);
            if (cola != null) {
                for (String rec : cola) {
                    String[] partes = rec.split(",", -1);
                    if (partes.length > 1) {
                        enTransito.remove(partes[1]);
                    }
                }
            }
            cupoPorPiso.remove(piso);
            versionTopologia++;
        }
        elevador.desconectarPiso(piso);
        registrarEvento("Piso " + piso + " desconectado");
    }

    public Topologia getTopologia() {
        synchronized (lockTopologia) {
            return new Topologia(versionTopologia, 1, List.copyOf(pisosActivos));
        }
    }

    public boolean pisoActivo(int piso) {
        return pisosActivos.contains(piso);
    }

    // Vehículo que migra a otro piso: queda encolado hasta que ese piso lo pida.
    public boolean encolarMigracion(int destino, String rec) {
        synchronized (lockTopologia) {
            if (!pisosActivos.contains(destino)) {
                return false;
            }
            migraciones.computeIfAbsent(destino, k -> new ConcurrentLinkedQueue<>()).add(rec);
            String[] f = rec.split(",", -1);
            if (f.length >= 4) {
                enTransito.put(f[1], destino + "," + rec);
            }
        }
        registrarEvento("Migración encolada hacia Piso " + destino);
        return true;
    }

    // Vacía la cola de migraciones pendientes de un piso.
    public List<String> recibirMigraciones(int piso) {
        List<String> lista = new ArrayList<>();
        synchronized (lockTopologia) {
            if (!pisosActivos.contains(piso)) {
                return lista;
            }
            ConcurrentLinkedQueue<String> cola = migraciones.get(piso);
            if (cola != null) {
                for (String r; (r = cola.poll()) != null; ) {
                    lista.add(r);
                    String[] f = r.split(",", -1);
                    if (f.length >= 2) {
                        enTransito.remove(f[1]);
                    }
                }
            }
        }
        return lista;
    }

    public Map<String, String> getEnTransito() {
        return Map.copyOf(enTransito);
    }

    public void publicarEscena(int piso, Escena e) {
    e.pisoElevador = elevador.getPisoActual();
    e.puertasElevadorAbiertas = elevador.isPuertasAbiertas();
    e.dirElevador = elevador.getDireccion();
    e.cabinaOcup = elevador.getOcupados();
    e.cabinaCap = elevador.getCapacidad();
    escenas.put(piso, e);
}

    public Map<Integer, Escena> getEscenas() {
        return escenas;
    }

    public Set<Integer> getPisosActivos() {
        return pisosActivos;
    }

    public boolean intentarEntrar(int piso, String clave) {
        BufferGenerico b = buffer(piso, clave);
        return b != null && b.intentarEntrar();
    }

    public void salir(int piso, String clave) {
        BufferGenerico b = buffer(piso, clave);
        if (b != null) {
            b.salir();
        }
    }

    public void liberarTodo(int piso, Set<String> sostenidos) {
        for (String clave : sostenidos) {
            salir(piso, clave);
        }
        sostenidos.clear();
    }

    private BufferGenerico buffer(int piso, String clave) {
        return switch (clave) {
            case "CV" -> cvCasetaEntrada;
            case "CS" -> csCasetaSalida;
            case "CP" -> cpCasetaPeatonal;
            case "EC" -> ecCabinaElevador;
            case "AP" -> cupoPorPiso.get(piso);
            default -> null;
        };
    }

    // Resumen en una sola línea para la consulta ESTADO del protocolo TCP.
    public String resumenLinea() {
        StringBuilder sb = new StringBuilder();
        sb.append(linea(cvCasetaEntrada)).append(linea(csCasetaSalida))
                .append(linea(cpCasetaPeatonal)).append(linea(ecCabinaElevador));
        cupoPorPiso.forEach((id, ap) -> sb.append(linea(ap)));
        return sb.toString().trim();
    }

    private String linea(BufferGenerico b) {
        return String.format("%s:%d/%d  ", b.getNombre(), b.getOcupados(), b.getCapacidadM());
    }

    public Map<Integer, BufferGenerico> getCupoPorPiso() {
        return cupoPorPiso;
    }

    public int getPisosRegistrados() {
        return pisosActivos.size();
    }
}