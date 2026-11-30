package cliente;

import modelo.Topologia;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

// Cliente del piso: mantiene una conexión persistente UTF-8 con el maestro
// para recursos globales, migraciones, sincronización de escena y control (pausa/velocidad).
public class ClienteMaestroTCP {

    public static class EstadoControl {
        public final double factor;
        public final boolean pausado;
        public final boolean detenido;
        public final Topologia topologia;

        public EstadoControl(double factor, boolean pausado, boolean detenido) {
            this(factor, pausado, detenido, null);
        }

        public EstadoControl(double factor, boolean pausado, boolean detenido, Topologia topologia) {
            this.factor = factor;
            this.pausado = pausado;
            this.detenido = detenido;
            this.topologia = topologia;
        }
    }

    private final String host;
    private final int puerto;
    private final Object lockSocket = new Object();
    private final Object lockControl = new Object();

    private volatile int idPiso = -1;
    private volatile int mCubiculosAuto;
    private volatile Topologia topologia = new Topologia(0, 1, List.of());
    private volatile double ultimoFactor = 1.0;
    private volatile boolean pausado;
    private volatile boolean detenido;

    private Socket socket;
    private PrintWriter out;
    private BufferedReader in;

    public ClienteMaestroTCP(String host, int puerto) {
        this.host = host;
        this.puerto = puerto;
    }

    // Reintenta hasta conectar y registrar el piso (sin retener lockSocket durante el sleep).
    public void conectar(int mCubiculosAuto) throws InterruptedException {
        this.mCubiculosAuto = mCubiculosAuto;
        while (!detenido) {
            synchronized (lockSocket) {
                if (socket != null && !socket.isClosed() && idPiso > 0) {
                    return;
                }
                try {
                    Socket s = new Socket(host, puerto);
                    s.setSoTimeout(3000);
                    PrintWriter pw = new PrintWriter(
                            new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                    socket = s;
                    out = pw;
                    in = br;

                    String registro = idPiso > 0
                            ? "RECONECTAR_PISO:" + idPiso
                            : "REGISTRAR_PISO:" + mCubiculosAuto;
                    String respuesta = enviarLineaInterno(registro);
                    if (respuesta != null && respuesta.startsWith("PISO:")) {
                        int asignado = Integer.parseInt(respuesta.substring(5).trim());
                        if (asignado > 0) {
                            idPiso = asignado;
                            return;
                        }
                    } else if (respuesta != null && respuesta.startsWith("ERR:")) {
                        cerrarSocketInterno();
                        if (respuesta.contains("límite de pisos configurado alcanzado")) {
                            throw new IllegalStateException(respuesta.substring(4));
                        }
                    }
                } catch (IOException | NumberFormatException e) {
                    cerrarSocketInterno();
                }
                cerrarSocketInterno();
            }
            Thread.sleep(1000);
        }
        throw new InterruptedException("Cliente detenido durante la conexión");
    }

    // PEDIR con reintento (polling): respeta pausa y detención sin bloquear SOLTAR.
    public void pedir(String buffer) throws InterruptedException {
        while (!detenido) {
            esperarSiPausado();
            if (!estaConectado()) {
                conectar(mCubiculosAuto);
                if (detenido) {
                    break;
                }
            }
            if ("OK".equals(enviarLinea("PEDIR:" + buffer))) {
                return;
            }
            Thread.sleep(150);
        }
        throw new InterruptedException("Cliente detenido esperando recurso " + buffer);
    }

    // SOLTAR es de mejor esfuerzo: si la conexión cayó, el maestro ya liberó el recurso.
    public void soltar(String buffer) {
        if (estaConectado()) {
            enviarLinea("SOLTAR:" + buffer);
        }
    }

    // Un solo intento de PEDIR (sin reintento): true si el maestro lo otorga.
    public boolean intentar(String buffer) {
        return !detenido && "OK".equals(enviarLinea("PEDIR:" + buffer));
    }

    // Pisos actualmente conectados al maestro (0 si no responde).
    public int pisos() {
        String r = enviarLinea("PISOS");
        try {
            return r != null ? Integer.parseInt(r.trim()) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // Entrega un vehículo migrante a otro piso (registro "tipo,id,fase,estancia").
    public boolean migrar(int destino, String rec) {
        return "OK".equals(enviarLinea("MIGRAR:" + destino + "," + rec));
    }

    // Registros de vehículos que migraron a este piso (vacío si no hay).
    public List<String> recibir() {
        String r = enviarLinea("RECIBIR");
        if (r == null || r.isBlank() || "NADA".equals(r.trim())) {
            return List.of();
        }
        return List.of(r.split("#", -1));
    }

    // Publica la escena del piso y recibe estado de control (velocidad, pausa, detención).
    public EstadoControl sincronizarControl(String escena) {
        String r = enviarLinea("SINCRONIZAR:" + escena);
        if (r == null) {
            return null;
        }
        int separador = r.indexOf('|');
        String controlTexto = separador < 0 ? r : r.substring(0, separador);
        EstadoControl control = parsearControl(controlTexto);
        if (separador >= 0 && r.substring(separador + 1).startsWith("TOPO:")) {
            try {
                topologia = Topologia.desdeTexto(r.substring(separador + 6));
            } catch (IllegalArgumentException ignored) {
                return control;
            }
        }
        return control == null ? null
                : new EstadoControl(control.factor, control.pausado, control.detenido, topologia);
    }

    // Compatibilidad directa: devuelve el factor de velocidad vigente (-1 si no hubo respuesta).
    public double sincronizar(String escena) {
        EstadoControl ctrl = sincronizarControl(escena);
        return ctrl != null ? ctrl.factor : -1;
    }

    public String intentarSubirElevador(String idViaje, int origen, int destino, boolean yaLlamo) {
        String respuesta = enviarLinea("ELEV_SUBIR:" + idViaje + "," + origen + "," + destino + ","
                + (yaLlamo ? 1 : 0));
        return respuesta == null ? "ESPERAR" : respuesta;
    }

    public String intentarBajarElevador(String idViaje, int destino) {
        String respuesta = enviarLinea("ELEV_BAJAR:" + idViaje + "," + destino);
        return respuesta == null ? "VIAJANDO" : respuesta;
    }

    public void cancelarElevador(String idViaje) {
        if (estaConectado()) {
            enviarLinea("ELEV_CANCELAR:" + idViaje);
        }
    }

    public Topologia getTopologia() {
        return topologia;
    }

    // Consulta explícita de control al maestro (si el servidor implementa comando CONTROL).
    public EstadoControl consultarControl() {
        return parsearControl(enviarLinea("CONTROL"));
    }

    public String estadoMaestro() {
        String r = enviarLinea("ESTADO");
        return r != null ? r : "(maestro no disponible)";
    }

    public int getIdPiso() {
        return idPiso;
    }

    public boolean estaConectado() {
        synchronized (lockSocket) {
            return socket != null && !socket.isClosed();
        }
    }

    public boolean estaPausado() {
        return pausado;
    }

    public boolean estaDetenido() {
        return detenido;
    }

    public void setPausado(boolean nuevoEstado) {
        synchronized (lockControl) {
            if (this.pausado != nuevoEstado) {
                this.pausado = nuevoEstado;
                if (!nuevoEstado) {
                    lockControl.notifyAll();
                }
            }
        }
    }

    // Bloquea al hilo agente mientras la simulación esté en pausa.
    public void esperarSiPausado() throws InterruptedException {
        synchronized (lockControl) {
            while (pausado && !detenido) {
                lockControl.wait();
            }
            if (detenido) {
                throw new InterruptedException("Simulación detenida");
            }
        }
    }

    // Cierre limpio definitivo (shutdown hook o señal DETENER del maestro).
    public void cerrarDefinitivo() {
        marcarDetenido();
        synchronized (lockSocket) {
            cerrarSocketInterno();
        }
    }

    private void marcarDetenido() {
        synchronized (lockControl) {
            detenido = true;
            pausado = false;
            lockControl.notifyAll();
        }
    }

    // Interpreta respuestas tipo "1.5", "0", "1.5,PAUSA", "1.5,true", "1.5,1",
    // "CONTROL:1.5,false" o "DETENER".
    private EstadoControl parsearControl(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        String upper = s.toUpperCase(Locale.ROOT);
        if (esComandoDetener(upper)) {
            marcarDetenido();
            return new EstadoControl(ultimoFactor, false, true);
        }
        if (upper.startsWith("CONTROL:")) {
            s = s.substring(8).trim();
        }

        String[] partes = s.split("[,;|:]");
        double factor = ultimoFactor;
        boolean hayFactor = false;
        Boolean nuevaPausa = null;
        boolean stop = false;

        for (String parte : partes) {
            String p = parte.trim();
            if (p.isEmpty()) {
                continue;
            }
            String pu = p.toUpperCase(Locale.ROOT);
            if (esComandoDetener(pu)) {
                stop = true;
                continue;
            }
            if ("PAUSA".equals(pu) || "PAUSADO".equals(pu) || "TRUE".equals(pu)) {
                nuevaPausa = Boolean.TRUE;
                continue;
            }
            if ("ACTIVO".equals(pu) || "CORRIENDO".equals(pu) || "REANUDAR".equals(pu) || "FALSE".equals(pu)) {
                nuevaPausa = Boolean.FALSE;
                continue;
            }
            try {
                double val = Double.parseDouble(p);
                if (!hayFactor) {
                    if (val <= 0.0) {
                        nuevaPausa = Boolean.TRUE;
                    } else {
                        factor = val;
                    }
                    hayFactor = true;
                } else if (nuevaPausa == null) {
                    nuevaPausa = (val != 0.0);
                }
            } catch (NumberFormatException ignored) {
                // Ignora tokens desconocidos
            }
        }

        if (!hayFactor && nuevaPausa == null && !stop) {
            return null;
        }
        boolean pausaFinal = nuevaPausa != null && nuevaPausa;
        if (hayFactor && factor > 0.0) {
            ultimoFactor = factor;
        }
        setPausado(pausaFinal);
        if (stop) {
            marcarDetenido();
        }
        return new EstadoControl(ultimoFactor, pausaFinal, stop);
    }

    private static boolean esComandoDetener(String token) {
        return "DETENER".equals(token) || "STOP".equals(token)
                || "APAGAR".equals(token) || "FIN".equals(token);
    }

    // Un solo comando en tránsito por conexión; null si el socket está caído.
    private String enviarLinea(String comando) {
        synchronized (lockSocket) {
            return enviarLineaInterno(comando);
        }
    }

    private String enviarLineaInterno(String comando) {
        if (socket == null || out == null || in == null) {
            return null;
        }
        try {
            out.println(comando);
            if (out.checkError()) {
                cerrarSocketInterno();
                return null;
            }
            String respuesta = in.readLine();
            if (respuesta == null) {
                cerrarSocketInterno();
            }
            return respuesta;
        } catch (IOException e) {
            cerrarSocketInterno();
            return null;
        }
    }

    // Cierra el socket pero conserva idPiso para no romper cálculos de piso durante reconexión.
    private void cerrarSocketInterno() {
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
        socket = null;
        out = null;
        in = null;
    }
}