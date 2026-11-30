package servidor;

import modelo.AgenteBase;
import modelo.Escena;
import modelo.EstadoBPMN;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Sistema maestro: escucha conexiones TCP de los pisos (clientes) y administra
// los recursos globales del estacionamiento (casetas, cupo Ap, cabina del elevador).
// Cada piso mantiene una conexión persistente atendida por un ManejadorPiso.
public class ServidorMaestroTCP extends AgenteBase {
    private final int puerto;
    private final RecursosMaestro recursosM;
    private final Set<Socket> sesionesActivas = ConcurrentHashMap.newKeySet();
    private final Object lockRegistro = new Object();
    private final Map<Integer, ManejadorPiso> sesionesPorPiso = new HashMap<>();
    private volatile boolean activo = true;
    private ServerSocket serverSocket;

    public ServidorMaestroTCP(String id, int puerto, RecursosMaestro recursosM) {
        super(id, "Servidor Maestro");
        this.puerto = puerto;
        this.recursosM = recursosM;
    }

    public int getPuerto() {
        return puerto;
    }

    public boolean isActivo() {
        return activo;
    }

    @Override
    public void run() {
        try {
            serverSocket = new ServerSocket(puerto);
            estadoActual = EstadoBPMN.ESCUCHANDO_PISOS;
            recursosM.registrarEvento("Servidor TCP escuchando en puerto " + puerto);
            while (activo && !Thread.currentThread().isInterrupted()) {
                try {
                    Socket cliente = serverSocket.accept();
                    sesionesActivas.add(cliente);
                    new Thread(new ManejadorPiso(cliente), "Sesion-Piso-Pendiente").start();
                } catch (SocketException se) {
                    break;
                }
            }
        } catch (IOException e) {
            recursosM.registrarEvento("Error en ServidorMaestroTCP: " + e.getMessage());
            System.err.println("Error en ServidorMaestroTCP: " + e.getMessage());
        } finally {
            estadoActual = EstadoBPMN.FINALIZADO;
            recursosM.registrarEvento("Servidor TCP detenido");
        }
    }

    public void detener() {
        activo = false;
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
        }
        for (Socket s : sesionesActivas) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        sesionesActivas.clear();
    }

    // Sesión TCP de un piso: registra, otorga y libera recursos del maestro.
    // Si la conexión cae, libera todo lo que el piso tenía tomado.
    private class ManejadorPiso implements Runnable {
        private final Socket socket;
        private final Set<String> sostenidos = ConcurrentHashMap.newKeySet();
        private int idPiso = -1;

        ManejadorPiso(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter out = new PrintWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {
                String linea;
                while (activo && (linea = in.readLine()) != null) {
                    out.println(procesar(linea));
                }
            } catch (IOException ignored) {
            } finally {
                sesionesActivas.remove(socket);
                if (idPiso > 0) {
                    recursosM.liberarTodo(idPiso, sostenidos);
                    synchronized (lockRegistro) {
                        if (sesionesPorPiso.remove(idPiso, this)) {
                            recursosM.desconectarPiso(idPiso);
                        }
                    }
                }
                try {
                    socket.close();
                } catch (IOException ignored) {
                }
            }
        }

        private String procesar(String linea) {
            String[] partes = linea.split(":", 2);
            return switch (partes[0]) {
                case "REGISTRAR_PISO" -> {
                    int mCu = 4;
                    try {
                        if (partes.length > 1) {
                            mCu = Math.max(1, Integer.parseInt(partes[1].trim()));
                        }
                        synchronized (lockRegistro) {
                            idPiso = recursosM.registrarPiso(mCu);
                            sesionesPorPiso.put(idPiso, this);
                        }
                        Thread.currentThread().setName("Sesion-Piso-" + idPiso);
                        yield "PISO:" + idPiso;
                    } catch (IllegalArgumentException | IllegalStateException e) {
                        yield "ERR:" + e.getMessage();
                    }
                }
                case "RECONECTAR_PISO" -> {
                    try {
                        int solicitado = Integer.parseInt(partes[1].trim());
                        synchronized (lockRegistro) {
                            if (sesionesPorPiso.containsKey(solicitado)
                                    || !recursosM.reconectarPiso(solicitado)) {
                                yield "ERR:PISO_NO_DISPONIBLE";
                            }
                            idPiso = solicitado;
                            sesionesPorPiso.put(idPiso, this);
                        }
                        Thread.currentThread().setName("Sesion-Piso-" + idPiso);
                        yield "PISO:" + idPiso;
                    } catch (RuntimeException e) {
                        yield "ERR:FORMATO_RECONEXION";
                    }
                }
                case "PEDIR" -> {
                    if (idPiso < 1 || partes.length < 2) {
                        yield "ERR:NO_REGISTRADO";
                    } else if (recursosM.intentarEntrar(idPiso, partes[1])) {
                        sostenidos.add(partes[1]);
                        yield "OK";
                    } else {
                        yield "OCUPADO";
                    }
                }
                case "SOLTAR" -> {
                    if (partes.length > 1) {
                        recursosM.salir(idPiso, partes[1]);
                        sostenidos.remove(partes[1]);
                    }
                    yield "OK";
                }
                case "ESTADO" -> recursosM.resumenLinea();
                case "PISOS" -> String.valueOf(recursosM.getPisosRegistrados());
                case "CONTROL" -> String.format(Locale.US, "%s:%.2f",
                        recursosM.isPausado() ? "PAUSA" : "ACTIVO", recursosM.factor());
                case "MIGRAR" -> {
                    String payload = partes.length > 1 ? partes[1] : "";
                    int coma = payload.indexOf(',');
                    if (coma > 0) {
                        try {
                            int destino = Integer.parseInt(payload.substring(0, coma).trim());
                            yield recursosM.encolarMigracion(destino, payload.substring(coma + 1))
                                    ? "OK" : "ERR:PISO_INACTIVO";
                        } catch (NumberFormatException e) {
                            yield "ERR:FORMATO";
                        }
                    }
                    yield "ERR:FORMATO";
                }
                case "RECIBIR" -> {
                    List<String> recs = idPiso > 0
                            ? recursosM.recibirMigraciones(idPiso)
                            : List.of();
                    yield recs.isEmpty() ? "NADA" : String.join("#", recs);
                }
                case "SINCRONIZAR" -> {
                    if (idPiso > 0 && partes.length > 1) {
                        recursosM.publicarEscena(idPiso, Escena.desdeTexto(partes[1]));
                    }
                    String control = String.format(Locale.US, "CONTROL:%.2f,%s",
                            recursosM.factor(), recursosM.isPausado() ? "PAUSA" : "ACTIVO");
                    yield control + "|TOPO:" + recursosM.getTopologia().aTexto();
                }
                case "ELEV_SUBIR" -> {
                    if (idPiso < 1 || partes.length < 2) {
                        yield "ERR:NO_REGISTRADO";
                    }
                    String[] p = partes[1].split(",", -1);
                    if (p.length != 4) {
                        yield "ERR:FORMATO";
                    }
                    try {
                        yield recursosM.elevador.intentarAbordar(idPiso, p[0], Integer.parseInt(p[1]),
                                Integer.parseInt(p[2]), "1".equals(p[3]));
                    } catch (NumberFormatException e) {
                        yield "ERR:FORMATO";
                    }
                }
                case "ELEV_BAJAR" -> {
                    if (idPiso < 1 || partes.length < 2) {
                        yield "ERR:NO_REGISTRADO";
                    }
                    String[] p = partes[1].split(",", -1);
                    if (p.length != 2) {
                        yield "ERR:FORMATO";
                    }
                    try {
                        yield recursosM.elevador.intentarDescender(idPiso, p[0], Integer.parseInt(p[1]));
                    } catch (NumberFormatException e) {
                        yield "ERR:FORMATO";
                    }
                }
                case "ELEV_CANCELAR" -> {
                    if (partes.length > 1) {
                        recursosM.elevador.cancelar(partes[1].trim());
                    }
                    yield "OK";
                }
                default -> "ERR:COMANDO_DESCONOCIDO";
            };
        }
    }
}