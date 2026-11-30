package servidor;

import modelo.Escena;

import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;

// Lienzo del edificio en el maestro: dibuja la escena del piso seleccionado
// (recibida por SINCRONIZAR) y suaviza las figuras hacia sus posiciones destino.
public class VisorEdificio extends JPanel {
    private final RecursosMaestro recursosM;
    private volatile int pisoVisto = 1;
    private final Map<String, Fig> figs = new ConcurrentHashMap<>(); // "piso:id" -> figura suavizada

    private static class Fig { double x, y, vx = -1, vy = -1; boolean ini; }
    private static VisorEdificio activo;
    private static boolean teclasInstaladas;

    public VisorEdificio(RecursosMaestro recursosM) {
        this.recursosM = recursosM;
        setPreferredSize(new Dimension(Escena.W, Escena.H));
        setToolTipText("");
        activo = this;
        new Timer(30, e -> {
            limpiarFigurasObsoletas();
            Escena esc = escenaVista();
            if (esc != null && !recursosM.isPausado()) {
                for (Escena.Ag a : esc.agentes) {
                    Fig f = figs.computeIfAbsent(esc.piso + ":" + a.id, k -> new Fig());
                    if (!f.ini) { f.x = a.x; f.y = a.y; f.vx = a.vx; f.vy = a.vy; f.ini = true; }
                    f.x += (a.x - f.x) * 0.30;
                    f.y += (a.y - f.y) * 0.30;
                    f.vx = a.vx < 0 ? -1 : f.vx + (a.vx - f.vx) * 0.30;
                    f.vy = a.vy < 0 ? -1 : f.vy + (a.vy - f.vy) * 0.30;
                }
            }
            repaint();
        }).start();
    }

    private void limpiarFigurasObsoletas() {
        Set<Integer> activos = recursosM.getPisosActivos();
        if (figs.isEmpty()) {
            return;
        }
        figs.keySet().removeIf(k -> {
            int sep = k.indexOf(':');
            if (sep <= 0) return true;
            try {
                int p = Integer.parseInt(k.substring(0, sep));
                return !activos.contains(p);
            } catch (NumberFormatException ex) {
                return true;
            }
        });
    }

    public int getPisoVisto() { return pisoVisto; }

    public void seleccionarPiso(int piso) {
        if (recursosM.getPisosActivos().contains(piso)) {
            pisoVisto = piso;
            repaint();
        }
    }

    private Escena escenaVista() {
        Escena e = recursosM.getEscenas().get(pisoVisto);
        if (e == null && !recursosM.getEscenas().isEmpty()) {
            e = recursosM.getEscenas().get(recursosM.getEscenas().keySet().iterator().next());
            if (e != null) {
                pisoVisto = e.piso;
            }
        }
        return e;
    }

    // ---- Teclas: Tab turbo, Espacio pausa, +/- velocidad, flechas cambian de piso ----
    public static synchronized void instalarTeclas() {
        if (teclasInstaladas) {
            return;
        }
        teclasInstaladas = true;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED) {
                return false;
            }
            Component foco = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (foco instanceof JTextComponent || SwingUtilities.getWindowAncestor(foco) instanceof JDialog) {
                return false;
            }
            return manejarTecla(e.getKeyCode());
        });
    }

    // Maneja una tecla sobre el visor activo; devuelve true si fue consumida.
    public static boolean manejarTecla(int keyCode) {
        VisorEdificio v = activo;
        if (v == null) {
            return false;
        }
        switch (keyCode) {
            case KeyEvent.VK_TAB -> {
                v.recursosM.turbo = !v.recursosM.turbo;
                v.recursosM.registrarEvento("Modo Turbo x4: " + (v.recursosM.turbo ? "ON" : "OFF"));
                return true;
            }
            case KeyEvent.VK_SPACE -> {
                v.recursosM.alternarPausa();
                return true;
            }
            case KeyEvent.VK_PLUS, KeyEvent.VK_ADD, KeyEvent.VK_EQUALS -> {
                v.ajustarVelocidad(0.1);
                return true;
            }
            case KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT -> {
                v.ajustarVelocidad(-0.1);
                return true;
            }
            case KeyEvent.VK_LEFT, KeyEvent.VK_UP -> {
                v.cambiarPiso(-1);
                return true;
            }
            case KeyEvent.VK_RIGHT, KeyEvent.VK_DOWN -> {
                v.cambiarPiso(1);
                return true;
            }
            default -> { }
        }
        return false;
    }

    public void ajustarVelocidad(double delta) {
        recursosM.velocidad = Math.max(0.1, Math.min(4.0,
                Math.round((recursosM.velocidad + delta) * 10) / 10.0));
    }

    // Cambia el piso mostrado dentro de los pisos conectados (sin wrap).
    public void cambiarPiso(int dir) {
        List<Integer> ids = List.copyOf(recursosM.getPisosActivos());
        int i = ids.indexOf(pisoVisto);
        int n = i + dir;
        if (n >= 0 && n < ids.size()) {
            pisoVisto = ids.get(n);
        }
    }

    // ---- Pintado ----
    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double esc = Math.min(getWidth() / (double) Escena.W, getHeight() / (double) Escena.H);
        double ox = (getWidth() - Escena.W * esc) / 2;
        double oy = (getHeight() - Escena.H * esc) / 2;
        g.translate(ox, oy);
        g.scale(esc, esc);

        Escena e = escenaVista();
        pintarBase(g, e);
        if (e == null) {
            g.setColor(new Color(90, 90, 90));
            g.setFont(new Font("SansSerif", Font.BOLD, 16));
            g.drawString("Esperando conexión de pisos en el puerto "
                    + recursosM.getConfiguracion().puertoMaestro + "...", 320, 290);
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            pintarStatus(g, 0);
            return;
        }

        // Cajones de auto: libre azul claro, ocupado rojo, cono si lo retiene un guardia.
        for (int s = 0; s < e.mCu; s++) {
            int[] c = Escena.cajon(e.mCu, s);
            int slot = s;
            boolean ocup = e.agentes.stream().anyMatch(a -> a.cu == slot && !"G".equals(a.forma));
            boolean cono = e.agentes.stream().anyMatch(a -> a.cu == slot && "G".equals(a.forma));
            g.setColor(ocup ? new Color(231, 76, 60) : new Color(174, 214, 241));
            g.fillRect(c[0], c[1], c[2], c[3]);
            g.setColor(Color.DARK_GRAY);
            g.drawRect(c[0], c[1], c[2], c[3]);
            if (cono) {
                dibujarCono(g, c[0] + c[2] / 2.0, c[1] + c[3] / 2.0);
            }
        }

        // Zona de maniobra Mz: punteada frente al cajón ocupado (o el 0 si libre).
        int mzSlot = -1;
        for (Escena.Ag a : e.agentes) {
            if (a.mz >= 0 && a.cu >= 0) { mzSlot = a.cu; }
        }
        int[] mz = Escena.rectMz(e.mCu, Math.max(0, mzSlot));
        g.setColor(mzSlot >= 0 ? new Color(231, 76, 60, 110) : new Color(120, 120, 120, 90));
        float[] dash = {6f, 5f};
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, dash, 0f));
        if (mzSlot >= 0) { g.fillRect(mz[0], mz[1], mz[2], mz[3]); }
        g.drawRect(mz[0], mz[1], mz[2], mz[3]);
        g.setStroke(new BasicStroke(1f));

        // Zona de bicis + rombos Cb.
        g.setColor(new Color(213, 245, 227));
        g.fillRect(130, 320, 120, 180);
        g.setColor(new Color(39, 174, 96));
        g.drawRect(130, 320, 120, 180);
        g.drawString("Bicis", 132, 334);
        for (int b = 0; b < e.mCb; b++) {
            int[] p = Escena.posCb(b);
            int slot = b;
            boolean ocup = e.agentes.stream().anyMatch(a -> a.cb == slot);
            g.setColor(ocup ? new Color(231, 76, 60) : new Color(52, 152, 219));
            int[] xs = {p[0], p[0] + 11, p[0], p[0] - 11};
            int[] ys = {p[1] - 11, p[1], p[1] + 11, p[1]};
            g.fillPolygon(xs, ys, 4);
            g.setColor(Color.DARK_GRAY);
            g.drawPolygon(xs, ys, 4);
        }

        // Cruces peatonales: cebra, rojo si hay alguien cruzando.
        pintarCruce(g, Escena.X1_X, e.x1p + e.x1a, "Xwalk1");
        pintarCruce(g, Escena.X2_X, e.x2p + e.x2a, "Xwalk2");

        // Elevador + cabina (estado y conteo GLOBAL del maestro).
        List<String> pasajerosGlobales = new ArrayList<>();
        for (Escena escPiso : recursosM.getEscenas().values()) {
            for (Escena.Ag ag : escPiso.agentes) {
                if ("Cabina".equals(ag.ubicacion)) {
                    pasajerosGlobales.add(ag.id + "(P" + escPiso.piso + ")");
                }
            }
        }

        boolean elevadorAqui = (e.pisoElevador == e.piso);

        // 1. Hueco / marco exterior del elevador
        g.setColor(elevadorAqui ? new Color(213, 245, 227) : new Color(236, 240, 241));
        g.fillRect(880, 320, 100, 110);
        if (elevadorAqui) {
            g.setColor(new Color(39, 174, 96));
            g.setStroke(new BasicStroke(2.5f));
            g.drawRect(880, 320, 100, 110);
            g.setStroke(new BasicStroke(1f));
        } else {
            g.setColor(Color.DARK_GRAY);
            g.drawRect(880, 320, 100, 110);
        }

        // 2. Etiqueta superior con piso actual, estado de puertas y ocupación
        String txtPisoElev = (e.pisoElevador == 0) ? "Univ(0)" : "P" + e.pisoElevador;
        String txtPuertas = e.puertasElevadorAbiertas ? "ABIERTO" : "CERRADO";
        g.setColor(elevadorAqui ? new Color(30, 132, 73) : Color.DARK_GRAY);
        g.drawString("Elev " + txtPisoElev + " [" + txtPuertas + "] "
                + e.cabinaOcup + "/" + e.cabinaCap, 845, 314);

        // 3. Cabina interior (verde si está en este piso; gris punteado si está en otro)
        if (elevadorAqui) {
            g.setColor(e.puertasElevadorAbiertas
                    ? new Color(46, 204, 113, 190)   // Verde brillante: puertas abiertas aquí
                    : new Color(39, 174, 96, 140));  // Verde medio: presente con puertas cerradas
            g.fillRect(895, 345, 70, 70);
            g.setColor(new Color(30, 132, 73));
            g.drawRect(895, 345, 70, 70);
        } else {
            g.setColor(new Color(220, 224, 226));
            g.fillRect(895, 345, 70, 70);
            float[] dashCabina = {4f, 4f};
            g.setColor(Color.GRAY);
            g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, dashCabina, 0f));
            g.drawRect(895, 345, 70, 70);
            g.setStroke(new BasicStroke(1f));
        }

        // 4. Pasajeros dentro de la cabina (solo se dibujan si la cabina está en este piso)
        if (elevadorAqui) {
            for (int k = 0; k < pasajerosGlobales.size(); k++) {
                int[] p = Escena.posCabina(k);
                g.setColor(new Color(230, 126, 34));
                g.fillOval(p[0] - 6, p[1] - 6, 12, 12);
                g.setColor(Color.DARK_GRAY);
                g.drawOval(p[0] - 6, p[1] - 6, 12, 12);
            }
        }

        // Fila QueueElevator: casillas Ew.
        g.setColor(Color.DARK_GRAY);
        g.drawRect(680, 460, 300, 40);
        g.drawString("QueueElevator", 682, 456);
        for (int i = 0; i < e.mEw; i++) {
            int[] p = Escena.posEw(i);
            int slot = i;
            boolean ocup = e.agentes.stream().anyMatch(a -> a.ew == slot);
            g.setColor(ocup ? new Color(231, 76, 60) : new Color(236, 240, 241));
            g.fillRect(p[0] - 8, p[1] - 8, 16, 16);
            g.setColor(Color.DARK_GRAY);
            g.drawRect(p[0] - 8, p[1] - 8, 16, 16);
        }

        // Depósito de conos Cn.
        for (int c = 0; c < e.mCn; c++) {
            int[] p = Escena.posCn(c);
            int slot = c;
            boolean enUso = e.agentes.stream().anyMatch(a -> a.cn == slot);
            g.setColor(enUso ? new Color(230, 126, 34) : new Color(244, 208, 63));
            int[] xs = {p[0], p[0] + 7, p[0] - 7};
            int[] ys = {p[1] - 8, p[1] + 6, p[1] + 6};
            g.fillPolygon(xs, ys, 3);
            g.setColor(Color.DARK_GRAY);
            g.drawPolygon(xs, ys, 3);
        }

        // Contadores de calle y aforo (rojo si están en uso).
        g.setColor(e.qOcup > 0 ? new Color(192, 57, 43) : Color.DARK_GRAY);
        g.drawString("Calle Q " + e.qOcup + "/" + e.qCap, 300, 156);
        g.setColor(e.aforoOcup > 0 ? new Color(192, 57, 43) : Color.DARK_GRAY);
        g.drawString("Aforo peatones " + e.aforoOcup + "/" + e.aforoCap, 430, 156);

        // Figuras de agentes.
        for (Escena.Ag a : e.agentes) {
            Fig f = figs.get(e.piso + ":" + a.id);
            double x = f != null ? f.x : a.x, y = f != null ? f.y : a.y;
            double vx = f != null ? f.vx : a.vx, vy = f != null ? f.vy : a.vy;
            // El vehículo queda dibujado en su cajón mientras el agente va a pie u oculto.
            if (vx >= 0 && !"V".equals(a.forma) && !"G".equals(a.forma)) {
                pintarVehiculo(g, a.tipo, vx, vy);
            }
            switch (a.forma) {
                case "V" -> pintarVehiculo(g, a.tipo, x, y);
                case "P" -> {
                    g.setColor(new Color(230, 126, 34));
                    g.fillOval((int) x - 7, (int) y - 7, 14, 14);
                    if ("Auto".equals(a.tipo) || "Ciclista".equals(a.tipo)) {
                        g.setColor("Auto".equals(a.tipo) ? new Color(41, 128, 185) : new Color(39, 174, 96));
                        g.setStroke(new BasicStroke(2.4f));
                        g.drawOval((int) x - 8, (int) y - 8, 16, 16);
                        g.setStroke(new BasicStroke(1f));
                    }
                    g.setColor(Color.DARK_GRAY);
                    g.drawOval((int) x - 7, (int) y - 7, 14, 14);
                }
                case "G" -> {
                    g.setColor(new Color(142, 68, 173));
                    g.fillRect((int) x - 7, (int) y - 7, 14, 14);
                    g.setColor(Color.DARK_GRAY);
                    g.drawRect((int) x - 7, (int) y - 7, 14, 14);
                }
                default -> { }
            }
        }

        pintarLeyenda(g);

        if (recursosM.isPausado()) {
            g.setColor(new Color(230, 126, 34, 220));
            g.fillRoundRect(Escena.W - 140, 16, 120, 26, 8, 8);
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 12));
            g.drawString("VISTA EN PAUSA", Escena.W - 130, 33);
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        }

        pintarStatus(g, e.pisos);
    }

    private void pintarLeyenda(Graphics2D g) {
        int y = Escena.H - 42;
        int x = 132;
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));

        g.setColor(new Color(52, 152, 219));
        g.fillRect(x, y - 9, 14, 9);
        g.setColor(Color.DARK_GRAY);
        g.drawRect(x, y - 9, 14, 9);
        g.drawString("Auto", x + 18, y);

        x += 62;
        g.setColor(new Color(39, 174, 96));
        g.fillOval(x, y - 10, 11, 11);
        g.setColor(Color.DARK_GRAY);
        g.drawOval(x, y - 10, 11, 11);
        g.drawString("Ciclista", x + 15, y);

        x += 72;
        g.setColor(new Color(230, 126, 34));
        g.fillOval(x, y - 10, 10, 10);
        g.setColor(Color.DARK_GRAY);
        g.drawOval(x, y - 10, 10, 10);
        g.drawString("Peatón", x + 14, y);

        x += 70;
        g.setColor(new Color(142, 68, 173));
        g.fillRect(x, y - 10, 10, 10);
        g.setColor(Color.DARK_GRAY);
        g.drawRect(x, y - 10, 10, 10);
        g.drawString("Guardia", x + 14, y);

        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
    }

    private void pintarVehiculo(Graphics2D g, String tipo, double x, double y) {
        if ("Ciclista".equals(tipo)) {
            g.setColor(new Color(39, 174, 96));
            g.fillOval((int) x - 9, (int) y - 9, 18, 18);
            g.setColor(Color.DARK_GRAY);
            g.drawOval((int) x - 9, (int) y - 9, 18, 18);
        } else {
            g.setColor(new Color(52, 152, 219));
            g.fillRect((int) x - 11, (int) y - 7, 22, 14);
            g.setColor(Color.DARK_GRAY);
            g.drawRect((int) x - 11, (int) y - 7, 22, 14);
        }
    }

    private void dibujarCono(Graphics2D g, double x, double y) {
        g.setColor(new Color(230, 126, 34));
        int[] xs = {(int) x, (int) x + 9, (int) x - 9};
        int[] ys = {(int) y - 11, (int) y + 8, (int) y + 8};
        g.fillPolygon(xs, ys, 3);
        g.setColor(Color.WHITE);
        g.fillRect((int) x - 6, (int) y, 12, 3);
    }

    private void pintarCruce(Graphics2D g, int x, int ocupantes, String nombre) {
        if (ocupantes > 0) {
            g.setColor(new Color(231, 76, 60, 130));
            g.fillRect(x, Escena.CARRIL_Y0, Escena.XW, Escena.CARRIL_Y1 - Escena.CARRIL_Y0);
        }
        g.setColor(Color.WHITE);
        for (int y = Escena.CARRIL_Y0 + 8; y < Escena.CARRIL_Y1 - 4; y += 22) {
            g.fillRect(x + 6, y, Escena.XW - 12, 9);
        }
        g.setColor(Color.DARK_GRAY);
        g.drawRect(x, Escena.CARRIL_Y0, Escena.XW, Escena.CARRIL_Y1 - Escena.CARRIL_Y0);
        g.drawString(nombre, x + 2, Escena.CARRIL_Y0 - 4);
    }

    private void pintarBase(Graphics2D g, Escena e) {
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, Escena.W, Escena.H);
        // Franja de afuera / rampa inferior
        g.setColor(new Color(245, 245, 245));
        g.fillRect(0, 0, 110, Escena.H);
        g.setColor(Color.DARK_GRAY);
        int piso = e != null ? e.piso : pisoVisto;
        int total = e != null ? e.pisos : 0;
        g.drawString(piso == 1 ? "Afuera / casetas" : "Rampa ↓ piso " + (piso - 1), 8, 20);
        if (piso == 1) {
            g.drawString("entra →", 8, 215);
            g.drawString("← sale", 8, 330);
        }
        // Piso
        g.setColor(new Color(250, 250, 250));
        g.fillRect(Escena.PISO_X, 10, Escena.PISO_W, Escena.H - 40);
        g.setColor(Color.DARK_GRAY);
        g.drawRect(Escena.PISO_X, 10, Escena.PISO_W, Escena.H - 40);
        g.drawString("Piso " + piso, Escena.PISO_X + 6, 26);
        g.drawString(total > 0 && piso < total ? "Rampa ↑ piso " + (piso + 1) : "Último piso",
                895, 156);
        // Carril Calle Q
        g.setColor(new Color(235, 235, 235));
        g.fillRect(Escena.PISO_X, Escena.CARRIL_Y0, Escena.PISO_W, Escena.CARRIL_Y1 - Escena.CARRIL_Y0);
        g.setColor(Color.GRAY);
        for (int x = Escena.PISO_X + 10; x < Escena.PISO_X + Escena.PISO_W - 20; x += 46) {
            g.drawLine(x, Escena.CARRIL_CY, x + 26, Escena.CARRIL_CY);
        }
    }

    private void pintarStatus(Graphics2D g, int total) {
        g.setColor(Color.BLACK);
        g.drawString(String.format(
                "Piso %d de %d · pisos: %s · ←/→ piso · +/- vel x%.1f · Tab x4: %s · Espacio pausa: %s",
                pisoVisto, total, recursosM.getPisosActivos(),
                recursosM.velocidad, recursosM.turbo ? "ON" : "OFF",
                recursosM.isPausado() ? "ON" : "OFF"), 12, Escena.H - 8);
    }

    // ---- Tooltips ----
    @Override
    public String getToolTipText(MouseEvent ev) {
        double esc = Math.min(getWidth() / (double) Escena.W, getHeight() / (double) Escena.H);
        double ox = (getWidth() - Escena.W * esc) / 2;
        double oy = (getHeight() - Escena.H * esc) / 2;
        double lx = (ev.getX() - ox) / esc, ly = (ev.getY() - oy) / esc;
        Escena e = escenaVista();
        if (e == null) {
            return null;
        }
        for (Escena.Ag a : e.agentes) {
            Fig f = figs.get(e.piso + ":" + a.id);
            double x = f != null ? f.x : a.x, y = f != null ? f.y : a.y;
            if (!"-".equals(a.forma) && Math.hypot(lx - x, ly - y) < 15) {
                return a.id + " · " + a.estado + " · " + a.ubicacion
                        + " · estancia " + (a.estanciaMs / 1000) + " s";
            }
            double vx = f != null ? f.vx : a.vx, vy = f != null ? f.vy : a.vy;
            if (vx >= 0 && Math.hypot(lx - vx, ly - vy) < 15) {
                return a.id + " (vehículo estacionado)";
            }
        }
        if (enRect(lx, ly, Escena.X1_X, Escena.CARRIL_Y0, Escena.XW, Escena.CARRIL_Y1 - Escena.CARRIL_Y0)) {
            return "Xwalk1 · cruzando p:" + e.x1p + " a:" + e.x1a + " · esperando " + e.x1w;
        }
        if (enRect(lx, ly, Escena.X2_X, Escena.CARRIL_Y0, Escena.XW, Escena.CARRIL_Y1 - Escena.CARRIL_Y0)) {
            return "Xwalk2 · cruzando p:" + e.x2p + " a:" + e.x2a + " · esperando " + e.x2w;
        }
        if (enRect(lx, ly, 680, 460, 300, 40)) {
            return "QueueElevator · esperando " + e.ewEsp;
        }
        if (enRect(lx, ly, 895, 345, 70, 70)) {
            List<String> ids = new ArrayList<>();
            for (Escena escPiso : recursosM.getEscenas().values()) {
                for (Escena.Ag a : escPiso.agentes) {
                    if ("Cabina".equals(a.ubicacion)) {
                        ids.add(a.id + "(P" + escPiso.piso + ")");
                    }
                }
            }
            String ubi = (e.pisoElevador == 0) ? "Universidad (0)" : "Piso " + e.pisoElevador;
            return "Elevador en " + ubi + " (" + (e.puertasElevadorAbiertas ? "Abierto" : "Cerrado") + ") · "
                    + e.cabinaOcup + "/" + e.cabinaCap + " · abordo: "
                    + (ids.isEmpty() ? "ninguno" : String.join(", ", ids));
        }
        for (Escena.Ag a : e.agentes) {
            if ("G".equals(a.forma) && a.cu >= 0) {
                int[] c = Escena.cajon(e.mCu, a.cu);
                if (enRect(lx, ly, c[0], c[1], c[2], c[3])) {
                    return "Bloqueador (cono) de " + a.id;
                }
            }
        }
        return null;
    }

    private static boolean enRect(double x, double y, int rx, int ry, int rw, int rh) {
        return x >= rx && x <= rx + rw && y >= ry && y <= ry + rh;
    }
}