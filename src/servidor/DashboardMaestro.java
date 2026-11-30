package servidor;

import modelo.BufferGenerico;
import modelo.Escena;
import modelo.EstadoBPMN;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Tablero del sistema maestro: barra de controles, canvas del edificio,
// tabla de agentes, resumen de recursos y bitácora TCP.
public class DashboardMaestro extends JFrame {
    private final JLabel[] tarjetas = new JLabel[6];
    private static final String[] ESTADOS_HILO =
            {"NEW", "RUNNABLE", "TIMED_WAITING", "WAITING", "BLOCKED", "TERMINATED"};

    private final RecursosMaestro recursosM;
    private final ServidorMaestroTCP servidor;
    private final VisorEdificio visor;

    private final JTextArea txtResumen = new JTextArea();
    private final JTextArea txtBitacora = new JTextArea();
    private final DefaultTableModel modeloTabla;
    private final JCheckBox chkSoloPiso = new JCheckBox("Solo piso visto");

    // Controles dinámicos de la barra superior
    private final JLabel lblPisoActual = new JLabel("Piso - / 0");
    private final JLabel lblVelocidad = new JLabel("x1.0");
    private final JToggleButton btnPausa = new JToggleButton("Pausar");
    private final JToggleButton btnTurbo = new JToggleButton("Turbo x4");
    private int ultimaVersionBitacora = -1;

    public DashboardMaestro(RecursosMaestro recursosM, int puerto) {
        this(recursosM, null, puerto);
    }

    public DashboardMaestro(RecursosMaestro recursosM, ServidorMaestroTCP servidor, int puerto) {
        this.recursosM = recursosM;
        this.servidor = servidor;

        setTitle("Sistema Maestro - Estacionamiento Vertical UP (puerto " + puerto + ")");
        setSize(1420, 880);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(8, 8));

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cerrarAplicacion();
            }
        });

        visor = new VisorEdificio(recursosM);
        VisorEdificio.instalarTeclas();

        setJMenuBar(construirMenuBar());

        // Zona norte: barra de herramientas + tarjetas de threads
        JPanel norte = new JPanel(new BorderLayout(4, 6));
        norte.add(construirBarraHerramientas(), BorderLayout.NORTH);
        norte.add(construirPanelThreads(), BorderLayout.CENTER);
        add(norte, BorderLayout.NORTH);

        // Panel derecho superior: pestañas de Recursos y Bitácora TCP
        txtResumen.setEditable(false);
        txtResumen.setFont(new Font("Monospaced", Font.PLAIN, 12));
        JScrollPane scrollResumen = new JScrollPane(txtResumen);

        txtBitacora.setEditable(false);
        txtBitacora.setFont(new Font("Monospaced", Font.PLAIN, 11));
        JScrollPane scrollBitacora = new JScrollPane(txtBitacora);

        JTabbedPane pestanas = new JTabbedPane();
        pestanas.addTab("Recursos y pisos", scrollResumen);
        pestanas.addTab("Bitácora TCP", scrollBitacora);

        // Panel derecho inferior: tabla de agentes con filtro opcional
        String[] columnas = {"Piso", "ID", "Tipo", "Estado Thread", "Estado BPMN",
                "Ubicación", "Retiene", "Estancia (s)"};
        modeloTabla = new DefaultTableModel(columnas, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        JTable tabla = new JTable(modeloTabla);
        tabla.setRowHeight(22);
        tabla.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int[] anchos = {45, 90, 70, 120, 220, 140, 140, 80};
        for (int i = 0; i < anchos.length; i++) {
            tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }

        JPanel panelTabla = new JPanel(new BorderLayout(4, 4));
        panelTabla.setBorder(BorderFactory.createTitledBorder("Agentes por piso"));
        JPanel barraTabla = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        chkSoloPiso.addActionListener(e -> refrescar());
        barraTabla.add(chkSoloPiso);
        panelTabla.add(barraTabla, BorderLayout.NORTH);
        panelTabla.add(new JScrollPane(tabla), BorderLayout.CENTER);

        JSplitPane derecha = new JSplitPane(JSplitPane.VERTICAL_SPLIT, pestanas, panelTabla);
        derecha.setResizeWeight(0.38);
        JSplitPane centro = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, visor, derecha);
        centro.setResizeWeight(0.66);
        add(centro, BorderLayout.CENTER);

        new Timer(300, e -> refrescar()).start();
        refrescar();
    }

    private JMenuBar construirMenuBar() {
        JMenuBar mb = new JMenuBar();

        JMenu mArchivo = new JMenu("Archivo");
        JMenuItem miConf = new JMenuItem("Configuración (.conf)...");
        miConf.addActionListener(e -> abrirConfiguracion());
        JMenuItem miSalir = new JMenuItem("Salir");
        miSalir.addActionListener(e -> cerrarAplicacion());
        mArchivo.add(miConf);
        mArchivo.addSeparator();
        mArchivo.add(miSalir);

        JMenu mSim = new JMenu("Simulación");
        JMenuItem miPausa = new JMenuItem("Pausar / Reanudar (Espacio)");
        miPausa.addActionListener(e -> {
            recursosM.alternarPausa();
            refrescar();
        });
        JMenuItem miTurbo = new JMenuItem("Alternar Turbo x4 (Tab)");
        miTurbo.addActionListener(e -> {
            recursosM.turbo = !recursosM.turbo;
            recursosM.registrarEvento("Modo Turbo x4: " + (recursosM.turbo ? "ON" : "OFF"));
            refrescar();
        });
        JMenuItem miMasVel = new JMenuItem("Aumentar velocidad (+0.1)");
        miMasVel.addActionListener(e -> {
            visor.ajustarVelocidad(0.1);
            refrescar();
        });
        JMenuItem miMenosVel = new JMenuItem("Reducir velocidad (-0.1)");
        miMenosVel.addActionListener(e -> {
            visor.ajustarVelocidad(-0.1);
            refrescar();
        });
        JMenuItem miPisoAnt = new JMenuItem("Piso anterior (←)");
        miPisoAnt.addActionListener(e -> {
            visor.cambiarPiso(-1);
            refrescar();
        });
        JMenuItem miPisoSig = new JMenuItem("Piso siguiente (→)");
        miPisoSig.addActionListener(e -> {
            visor.cambiarPiso(1);
            refrescar();
        });
        mSim.add(miPausa);
        mSim.add(miTurbo);
        mSim.addSeparator();
        mSim.add(miMasVel);
        mSim.add(miMenosVel);
        mSim.addSeparator();
        mSim.add(miPisoAnt);
        mSim.add(miPisoSig);

        JMenu mAyuda = new JMenu("Ayuda");
        JMenuItem miAtajos = new JMenuItem("Atajos de teclado");
        miAtajos.addActionListener(e -> JOptionPane.showMessageDialog(this,
                "← / → o ↑ / ↓ : Cambiar de piso\n"
                        + "+ / - : Ajustar velocidad base\n"
                        + "Tab : Activar/desactivar Turbo x4\n"
                        + "Espacio : Pausar/reanudar visor",
                "Atajos de teclado", JOptionPane.INFORMATION_MESSAGE));
        JMenuItem miCreditos = new JMenuItem("Acerca de / Créditos...");
        miCreditos.addActionListener(e -> abrirCreditos());
        mAyuda.add(miAtajos);
        mAyuda.addSeparator();
        mAyuda.add(miCreditos);

        mb.add(mArchivo);
        mb.add(mSim);
        mb.add(mAyuda);
        return mb;
    }

    private JToolBar construirBarraHerramientas() {
        JToolBar tb = new JToolBar();
        tb.setFloatable(false);

        JButton btnAnt = new JButton("◀ Piso");
        btnAnt.setFocusable(false);
        btnAnt.addActionListener(e -> {
            visor.cambiarPiso(-1);
            refrescar();
        });
        JButton btnSig = new JButton("Piso ▶");
        btnSig.setFocusable(false);
        btnSig.addActionListener(e -> {
            visor.cambiarPiso(1);
            refrescar();
        });
        lblPisoActual.setFont(new Font("SansSerif", Font.BOLD, 12));
        lblPisoActual.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));

        btnPausa.setFocusable(false);
        btnPausa.addActionListener(e -> {
            recursosM.setPausado(btnPausa.isSelected());
            refrescar();
        });

        btnTurbo.setFocusable(false);
        btnTurbo.addActionListener(e -> {
            recursosM.turbo = btnTurbo.isSelected();
            recursosM.registrarEvento("Modo Turbo x4: " + (recursosM.turbo ? "ON" : "OFF"));
            refrescar();
        });

        JButton btnMenos = new JButton("−");
        btnMenos.setFocusable(false);
        btnMenos.addActionListener(e -> {
            visor.ajustarVelocidad(-0.1);
            refrescar();
        });
        JButton btnMas = new JButton("+");
        btnMas.setFocusable(false);
        btnMas.addActionListener(e -> {
            visor.ajustarVelocidad(0.1);
            refrescar();
        });
        lblVelocidad.setFont(new Font("Monospaced", Font.BOLD, 12));
        lblVelocidad.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));

        JButton btnConf = new JButton("Configuración");
        btnConf.setFocusable(false);
        btnConf.addActionListener(e -> abrirConfiguracion());

        JButton btnCreditos = new JButton("Créditos");
        btnCreditos.setFocusable(false);
        btnCreditos.addActionListener(e -> abrirCreditos());

        tb.add(btnAnt);
        tb.add(lblPisoActual);
        tb.add(btnSig);
        tb.addSeparator();
        tb.add(btnPausa);
        tb.add(Box.createHorizontalStrut(4));
        tb.add(btnTurbo);
        tb.addSeparator();
        tb.add(new JLabel("Velocidad: "));
        tb.add(btnMenos);
        tb.add(lblVelocidad);
        tb.add(btnMas);
        tb.add(Box.createHorizontalGlue());
        tb.add(btnConf);
        tb.add(Box.createHorizontalStrut(4));
        tb.add(btnCreditos);
        return tb;
    }

    private JPanel construirPanelThreads() {
        JPanel panelThreads = new JPanel(new GridLayout(1, 6, 8, 8));
        panelThreads.setBorder(BorderFactory.createTitledBorder("Estado de los Threads (todos los pisos)"));
        Color[] colores = {new Color(230, 230, 250), new Color(220, 255, 220), new Color(220, 240, 255),
                new Color(255, 250, 205), new Color(255, 220, 220), new Color(235, 235, 235)};
        for (int i = 0; i < ESTADOS_HILO.length; i++) {
            tarjetas[i] = new JLabel(ESTADOS_HILO[i] + ": 0", SwingConstants.CENTER);
            tarjetas[i].setOpaque(true);
            tarjetas[i].setBackground(colores[i]);
            tarjetas[i].setFont(new Font("SansSerif", Font.BOLD, 13));
            tarjetas[i].setBorder(BorderFactory.createLineBorder(Color.GRAY));
            tarjetas[i].setPreferredSize(new Dimension(150, 38));
            panelThreads.add(tarjetas[i]);
        }
        return panelThreads;
    }

    private void abrirConfiguracion() {
        new VentanaConfiguracion(this, recursosM).setVisible(true);
        refrescar();
    }

    private void abrirCreditos() {
        new DialogoCreditos(this).setVisible(true);
    }

    private void cerrarAplicacion() {
        if (servidor != null) {
            servidor.detener();
        }
        dispose();
        System.exit(0);
    }

    private void refrescar() {
        Map<Integer, Escena> escenas = recursosM.getEscenas();

        // Sincronizar barra superior
        int conectados = recursosM.getPisosRegistrados();
        lblPisoActual.setText(conectados > 0
                ? "Piso " + visor.getPisoVisto() + " / " + conectados
                : "Sin pisos");
        lblVelocidad.setText(String.format(Locale.US, "x%.1f", recursosM.factor()));
        btnPausa.setSelected(recursosM.isPausado());
        btnPausa.setText(recursosM.isPausado() ? "Reanudar" : "Pausar");
        btnTurbo.setSelected(recursosM.turbo);

        // Tarjetas de threads (suma global)
        int[] conteo = new int[ESTADOS_HILO.length];
        for (Escena e : escenas.values()) {
            for (Escena.Ag a : e.agentes) {
                for (int i = 0; i < ESTADOS_HILO.length; i++) {
                    if (ESTADOS_HILO[i].equals(a.hilo)) {
                        conteo[i]++;
                    }
                }
            }
        }
        for (int i = 0; i < ESTADOS_HILO.length; i++) {
            tarjetas[i].setText(ESTADOS_HILO[i] + ": " + conteo[i]);
        }

        // Resumen de recursos
        StringBuilder sb = new StringBuilder();
        sb.append("=== CONTROL MAESTRO ===\n");
        sb.append(String.format(Locale.US, "• Estado: %s | Vel base: x%.1f | Turbo: %s | Factor: x%.1f%n",
                recursosM.isPausado() ? "PAUSADO" : "ACTIVO",
                recursosM.velocidad, recursosM.turbo ? "ON" : "OFF", recursosM.factor()));
        sb.append("\n=== RECURSOS GLOBALES ===\n");
        sb.append(linea(recursosM.cvCasetaEntrada));
        sb.append(linea(recursosM.csCasetaSalida));
        sb.append(linea(recursosM.cpCasetaPeatonal));
        sb.append(linea(recursosM.ecCabinaElevador));
        sb.append("\n=== CUPO DE ADMISIÓN POR PISO (Ap) ===\n");
        for (Map.Entry<Integer, BufferGenerico> en : recursosM.getCupoPorPiso().entrySet()) {
            sb.append(linea(en.getValue()));
        }
        sb.append("\n=== PISOS ===\n");
        Map<String, Integer> porTipo = new java.util.TreeMap<>();
        Map<String, Integer> porBpmn = new java.util.TreeMap<>();
        for (Escena e : escenas.values()) {
            for (Escena.Ag a : e.agentes) {
                porTipo.merge(a.tipo, 1, Integer::sum);
                porBpmn.merge(a.estado, 1, Integer::sum);
            }
        }
        sb.append("\n=== TOTALES POR TIPO Y ESTADO BPMN ===\n");
        sb.append("• Tipos: ").append(porTipo).append('\n');
        porBpmn.forEach((k, v) -> sb.append("  - ").append(k).append(": ").append(v).append('\n'));

        sb.append("\n=== PISOS Y OCUPACIÓN DE BUFFERS ===\n");
        for (Map.Entry<Integer, Escena> en : escenas.entrySet()) {
            Escena e = en.getValue();
            long fin = e.agentes.stream().filter(a -> "FINALIZADO".equals(a.estado)).count();
            sb.append(String.format(
                    "piso %d: agentes=%d fin=%d | Cu=%d/%d Cb=%d/%d Q=%d/%d Ew=%d/%d Mz=%d/1 Cn=%d/%d aforo=%d/%d%n",
                    e.piso, e.agentes.size(), fin,
                    contar(e, "cu"), e.mCu, contar(e, "cb"), e.mCb,
                    e.qOcup, e.qCap, e.ewOcup, e.mEw, e.mzOcup, e.cnOcup, e.cnCap,
                    e.aforoOcup, e.aforoCap));
            sb.append("   Cu ocupados por: ").append(idsEnBuffer(e, "cu")).append('\n');
            sb.append("   Cb ocupados por: ").append(idsEnBuffer(e, "cb")).append('\n');
            sb.append("   Q  ocupados por: ").append(idsEnBuffer(e, "q")).append('\n');
            sb.append("   Ew ocupados por: ").append(idsEnBuffer(e, "ew")).append('\n');
            sb.append("   Cn ocupados por: ").append(idsEnBuffer(e, "cn")).append('\n');
        }
        txtResumen.setText(sb.toString());

        // Bitácora TCP (solo redibuja si hubo cambios)
        int ver = recursosM.getVersionBitacora();
        if (ver != ultimaVersionBitacora) {
            ultimaVersionBitacora = ver;
            StringBuilder sbLog = new StringBuilder();
            for (String linea : recursosM.getBitacora()) {
                sbLog.append(linea).append('\n');
            }
            txtBitacora.setText(sbLog.toString());
            txtBitacora.setCaretPosition(0);
        }

        // Tabla de agentes
        int pisoFiltro = visor.getPisoVisto();
        boolean filtrar = chkSoloPiso.isSelected();
        List<Object[]> filas = new ArrayList<>();
        for (Escena e : escenas.values()) {
            if (filtrar && e.piso != pisoFiltro) {
                continue;
            }
            for (Escena.Ag a : e.agentes) {
                String est;
                try {
                    est = EstadoBPMN.valueOf(a.estado).toString();
                } catch (IllegalArgumentException ex) {
                    est = a.estado;
                }
                filas.add(new Object[]{e.piso, a.id, a.tipo, a.hilo, est, a.ubicacion,
                        a.retiene, a.estanciaMs / 1000});
            }
        }
        for (String val : recursosM.getEnTransito().values()) {
            String[] f = val.split(",", -1); // destino,tipo,id,fase,estancia
            if (f.length >= 5) {
                int dest = Integer.parseInt(f[0]);
                String tipo = "bike".equals(f[1]) ? "Ciclista" : "Auto";
                String estBpmn = "SUBIENDO".equals(f[3])
                        ? EstadoBPMN.SUBIENDO_RAMPA.toString()
                        : EstadoBPMN.BAJANDO_RAMPA.toString();
                filas.add(new Object[]{dest, f[2], tipo, "TRANSITO_TCP", estBpmn,
                        "En rampa -> Piso " + dest, "-", Integer.parseInt(f[4]) / 1000});
            }
        }
        filas.sort((f1, f2) -> {
            int c = Integer.compare((int) f1[0], (int) f2[0]);
            return c != 0 ? c : String.valueOf(f1[1]).compareTo(String.valueOf(f2[1]));
        });
        modeloTabla.setRowCount(filas.size());
        for (int i = 0; i < filas.size(); i++) {
            Object[] f = filas.get(i);
            for (int c = 0; c < f.length; c++) {
                modeloTabla.setValueAt(f[c], i, c);
            }
        }
    }

    private int contar(Escena e, String slot) {
        int n = 0;
        for (Escena.Ag a : e.agentes) {
            int v = switch (slot) {
                case "cu" -> a.cu;
                case "cb" -> a.cb;
                default -> -1;
            };
            if (v >= 0) {
                n++;
            }
        }
        return n;
    }

    private String linea(BufferGenerico b) {
        return String.format("• %s: %d/%d ocupados.%n", b.getNombre(), b.getOcupados(), b.getCapacidadM());
    }

    private String idsEnBuffer(Escena e, String buf) {
        List<String> ids = new ArrayList<>();
        for (Escena.Ag a : e.agentes) {
            int slot = switch (buf) {
                case "cu" -> a.cu;
                case "cb" -> a.cb;
                case "q"  -> a.q;
                case "ew" -> a.ew;
                case "cn" -> a.cn;
                case "mz" -> a.mz;
                default -> -1;
            };
            if (slot >= 0) {
                ids.add(a.id + "(#" + (slot + 1) + ")");
            }
        }
        return ids.isEmpty() ? "ninguno" : String.join(", ", ids);
    }
}