package servidor;

import modelo.BufferGenerico;
import modelo.Escena;
import modelo.EstadoBPMN;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Tablero del sistema maestro: canvas del edificio, tabla de agentes de todos
// los pisos y resumen de recursos, alimentados por las escenas SINCRONIZAR.
public class DashboardMaestro extends JFrame {
    private final RecursosMaestro recursosM;
    private final VisorEdificio visor;
    private final JLabel[] tarjetas = new JLabel[5];
    private static final String[] ESTADOS_HILO =
            {"RUNNABLE", "TIMED_WAITING", "WAITING", "BLOCKED", "TERMINATED"};
    private final JTextArea txtResumen = new JTextArea();
    private final DefaultTableModel modeloTabla;

    public DashboardMaestro(RecursosMaestro recursosM, int puerto) {
        this.recursosM = recursosM;

        setTitle("Sistema Maestro - Estacionamiento Vertical UP (puerto " + puerto + ")");
        setSize(1400, 850);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(8, 8));

        // Arriba: tarjetas de estado de threads (suma de todos los pisos)
        JPanel panelThreads = new JPanel(new GridLayout(1, 5, 8, 8));
        panelThreads.setBorder(BorderFactory.createTitledBorder("Estado de los Threads (todos los pisos)"));
        Color[] colores = {new Color(220, 255, 220), new Color(220, 240, 255),
                new Color(255, 250, 205), new Color(255, 220, 220), new Color(235, 235, 235)};
        for (int i = 0; i < ESTADOS_HILO.length; i++) {
            tarjetas[i] = new JLabel(ESTADOS_HILO[i] + ": 0", SwingConstants.CENTER);
            tarjetas[i].setOpaque(true);
            tarjetas[i].setBackground(colores[i]);
            tarjetas[i].setFont(new Font("SansSerif", Font.BOLD, 13));
            tarjetas[i].setBorder(BorderFactory.createLineBorder(Color.GRAY));
            tarjetas[i].setPreferredSize(new Dimension(150, 40));
            panelThreads.add(tarjetas[i]);
        }
        add(panelThreads, BorderLayout.NORTH);

        // Centro: canvas izquierda; derecha recursos (arriba) + tabla (abajo)
        visor = new VisorEdificio(recursosM);
        VisorEdificio.instalarTeclas();

        txtResumen.setEditable(false);
        txtResumen.setFont(new Font("Monospaced", Font.PLAIN, 12));
        JScrollPane scrollResumen = new JScrollPane(txtResumen);
        scrollResumen.setBorder(BorderFactory.createTitledBorder("Recursos y pisos"));

        String[] columnas = {"Piso", "ID", "Tipo", "Estado Thread", "Estado BPMN",
                "Ubicación", "Retiene", "Estancia (s)"};
        modeloTabla = new DefaultTableModel(columnas, 0);
        JTable tabla = new JTable(modeloTabla);
        tabla.setRowHeight(22);
        tabla.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int[] anchos = {45, 90, 70, 120, 220, 140, 140, 80};
        for (int i = 0; i < anchos.length; i++) {
            tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }
        JScrollPane scrollTabla = new JScrollPane(tabla);
        scrollTabla.setBorder(BorderFactory.createTitledBorder("Agentes por piso"));

        JSplitPane derecha = new JSplitPane(JSplitPane.VERTICAL_SPLIT, scrollResumen, scrollTabla);
        derecha.setResizeWeight(0.35);
        JSplitPane centro = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, visor, derecha);
        centro.setResizeWeight(0.68);
        add(centro, BorderLayout.CENTER);

        new Timer(300, e -> refrescar()).start();
    }

    private void refrescar() {
        Map<Integer, Escena> escenas = recursosM.getEscenas();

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
        sb.append("=== RECURSOS GLOBALES (BUFFER 1) ===\n");
        sb.append(linea(recursosM.cvCasetaEntrada));
        sb.append(linea(recursosM.csCasetaSalida));
        sb.append(linea(recursosM.cpCasetaPeatonal));
        sb.append(linea(recursosM.ecCabinaElevador));
        sb.append("\n=== CUPO DE ADMISIÓN POR PISO (Ap) ===\n");
        for (Map.Entry<Integer, BufferGenerico> en : recursosM.getCupoPorPiso().entrySet()) {
            sb.append(linea(en.getValue()));
        }
        sb.append("\n=== PISOS ===\n");
        for (Map.Entry<Integer, Escena> en : escenas.entrySet()) {
            Escena e = en.getValue();
            long fin = e.agentes.stream().filter(a -> "FINALIZADO".equals(a.estado)).count();
            sb.append(String.format("piso %d: agentes=%d finalizados=%d cu=%d cb=%d Q=%d/%d Ew<=%d aforo=%d/%d X1:%dp/%da X2:%dp/%da%n",
                    e.piso, e.agentes.size(), fin,
                    contar(e, "cu"), contar(e, "cb"), e.qOcup, e.qCap, e.mEw,
                    e.aforoOcup, e.aforoCap, e.x1p, e.x1a, e.x2p, e.x2a));
        }
        txtResumen.setText(sb.toString());

        // Tabla de agentes
        List<Object[]> filas = new ArrayList<>();
        for (Escena e : escenas.values()) {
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
}
