package servidor;

import modelo.ConfiguracionSimulador;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Diálogo de configuración del sistema maestro:
// - En ejecución: ajusta velocidad/turbo en vivo y permite editar y guardar el archivo .conf.
// - Al inicio (sin argumentos CLI): permite seleccionar y validar el archivo .conf antes de arrancar.
public class VentanaConfiguracion extends JDialog {
    public record SeleccionInicial(String rutaConf, ConfiguracionSimulador cfg) {}

    private final RecursosMaestro recursosM;
    private final boolean modoInicial;

    private final JTextField txtRuta = new JTextField(30);
    private final JSpinner spVelocidad;
    private final JCheckBox chkTurbo = new JCheckBox("Activar modo Turbo (x4)");
    private final DefaultTableModel modeloConf;
    private final JTable tablaConf;

    private List<String> lineasOriginales = new ArrayList<>();
    private SeleccionInicial resultadoInicial;

    // Modo en vivo desde DashboardMaestro
    public VentanaConfiguracion(Frame owner, RecursosMaestro recursosM) {
        this(owner, recursosM, false, recursosM.getRutaConf());
    }

    // Modo selector inicial (cuando MainServidor arranca sin argumentos)
    private VentanaConfiguracion(Frame owner, RecursosMaestro recursosM, boolean modoInicial, String rutaInicial) {
        super(owner, modoInicial
                ? "Configuración Inicial - Sistema Maestro"
                : "Configuración del Sistema Maestro", true);
        this.recursosM = recursosM;
        this.modoInicial = modoInicial;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        double velInicial = recursosM != null ? recursosM.velocidad : 1.0;
        spVelocidad = new JSpinner(new SpinnerNumberModel(velInicial, 0.1, 4.0, 0.1));
        ((JSpinner.DefaultEditor) spVelocidad.getEditor()).getTextField().setColumns(5);
        if (recursosM != null) {
            chkTurbo.setSelected(recursosM.turbo);
        }

        JPanel raiz = new JPanel(new BorderLayout(10, 10));
        raiz.setBorder(new EmptyBorder(12, 14, 12, 14));

        // Panel superior: parámetros en vivo (solo si el maestro ya está iniciado) + selector de .conf
        JPanel norte = new JPanel();
        norte.setLayout(new BoxLayout(norte, BoxLayout.Y_AXIS));

        if (!modoInicial && recursosM != null) {
            JPanel panelVivo = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 6));
            panelVivo.setBorder(BorderFactory.createTitledBorder("Control en vivo del Maestro"));
            panelVivo.add(new JLabel("Velocidad base:"));
            panelVivo.add(spVelocidad);
            panelVivo.add(chkTurbo);
            panelVivo.add(new JLabel("  |  Puerto: " + recursosM.getConfiguracion().puertoMaestro
                    + "  |  Cabina Ec: " + recursosM.ecCabinaElevador.getCapacidadM()));
            norte.add(panelVivo);
            norte.add(Box.createVerticalStrut(8));
        }

        JPanel panelArchivo = new JPanel(new BorderLayout(8, 0));
        panelArchivo.setBorder(BorderFactory.createTitledBorder("Archivo de configuración (.conf)"));
        txtRuta.setEditable(false);
        JButton btnBuscar = new JButton("Examinar...");
        btnBuscar.addActionListener(e -> elegirArchivo());
        panelArchivo.add(txtRuta, BorderLayout.CENTER);
        panelArchivo.add(btnBuscar, BorderLayout.EAST);
        norte.add(panelArchivo);

        raiz.add(norte, BorderLayout.NORTH);

        // Centro: tabla editable clave=valor del archivo .conf
        modeloConf = new DefaultTableModel(new String[]{"Parámetro", "Valor"}, 0) {
            @Override
            public boolean isCellEditable(int row, int col) {
                return col == 1;
            }
        };
        tablaConf = new JTable(modeloConf);
        tablaConf.setRowHeight(24);
        tablaConf.getColumnModel().getColumn(0).setPreferredWidth(240);
        tablaConf.getColumnModel().getColumn(1).setPreferredWidth(160);
        JScrollPane scroll = new JScrollPane(tablaConf);
        scroll.setPreferredSize(new Dimension(480, 260));
        scroll.setBorder(BorderFactory.createTitledBorder(
                "Parámetros del archivo .conf (doble clic en Valor para editar)"));
        raiz.add(scroll, BorderLayout.CENTER);

        // Pie: nota + botones
        JPanel pie = new JPanel(new BorderLayout());
        JLabel lblNota = new JLabel(modoInicial
                ? "Seleccione o edite el archivo .conf para iniciar el sistema maestro."
                : "Los cambios de velocidad/turbo aplican al instante; el archivo .conf se usa al reiniciar.");
        lblNota.setFont(new Font("SansSerif", Font.ITALIC, 11));
        lblNota.setForeground(new Color(90, 90, 90));
        pie.add(lblNota, BorderLayout.WEST);

        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton btnGuardar = new JButton("Guardar .conf");
        btnGuardar.addActionListener(e -> guardarArchivo(true));

        JButton btnAplicar = new JButton(modoInicial ? "Iniciar Maestro" : "Aplicar");
        btnAplicar.addActionListener(e -> aplicar());

        JButton btnCancelar = new JButton("Cancelar");
        btnCancelar.addActionListener(e -> dispose());

        botones.add(btnGuardar);
        botones.add(btnAplicar);
        botones.add(btnCancelar);
        pie.add(botones, BorderLayout.SOUTH);
        raiz.add(pie, BorderLayout.SOUTH);

        setContentPane(raiz);
        pack();
        setLocationRelativeTo(owner);

        if (rutaInicial != null && !rutaInicial.isBlank() && new File(rutaInicial).isFile()) {
            cargarArchivo(new File(rutaInicial));
        } else {
            File sugerido = detectarConfPorDefecto();
            if (sugerido != null) {
                cargarArchivo(sugerido);
            }
        }
    }

    public static SeleccionInicial seleccionarArchivoInicial(Frame owner) {
        VentanaConfiguracion dlg = new VentanaConfiguracion(owner, null, true, null);
        dlg.setVisible(true);
        return dlg.resultadoInicial;
    }

    private File detectarConfPorDefecto() {
        String[] candidatos = {"simulador.conf", "config.conf", "maestro.conf", "estacionamiento.conf"};
        for (String nombre : candidatos) {
            File f = new File(nombre);
            if (f.isFile()) {
                return f;
            }
        }
        File dir = new File(".");
        File[] encontrados = dir.listFiles((d, name) -> name.endsWith(".conf"));
        if (encontrados != null && encontrados.length > 0) {
            return encontrados[0];
        }
        return null;
    }

    private void elegirArchivo() {
        JFileChooser fc = new JFileChooser(new File("."));
        fc.setDialogTitle("Seleccionar archivo de configuración (.conf)");
        fc.setFileFilter(new FileNameExtensionFilter("Archivos de configuración (*.conf)", "conf"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            cargarArchivo(fc.getSelectedFile());
        }
    }

    private void cargarArchivo(File archivo) {
        try {
            lineasOriginales = Files.readAllLines(archivo.toPath(), StandardCharsets.UTF_8);
            txtRuta.setText(archivo.getPath());
            modeloConf.setRowCount(0);
            for (String linea : lineasOriginales) {
                String limpia = linea.trim();
                if (limpia.isEmpty() || limpia.startsWith("#") || limpia.startsWith("//")) {
                    continue;
                }
                int eq = limpia.indexOf('=');
                if (eq > 0) {
                    String clave = limpia.substring(0, eq).trim();
                    String valor = limpia.substring(eq + 1).trim();
                    modeloConf.addRow(new Object[]{clave, valor});
                }
            }
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                    "No se pudo leer el archivo: " + ex.getMessage(),
                    "Error al abrir .conf", JOptionPane.ERROR_MESSAGE);
        }
    }

    private boolean guardarArchivo(boolean mostrarConfirmacion) {
        detenerEdicionTabla();
        String ruta = txtRuta.getText().trim();
        if (ruta.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "Primero seleccione un archivo .conf.",
                    "Sin archivo", JOptionPane.WARNING_MESSAGE);
            return false;
        }
        Map<String, String> valores = new LinkedHashMap<>();
        for (int i = 0; i < modeloConf.getRowCount(); i++) {
            String k = String.valueOf(modeloConf.getValueAt(i, 0)).trim();
            String v = String.valueOf(modeloConf.getValueAt(i, 1)).trim();
            if (!k.isEmpty()) {
                valores.put(k, v);
            }
        }

        List<String> salida = new ArrayList<>();
        Map<String, String> pendientes = new LinkedHashMap<>(valores);
        for (String orig : lineasOriginales) {
            String limpia = orig.trim();
            int eq = limpia.indexOf('=');
            if (!limpia.isEmpty() && !limpia.startsWith("#") && !limpia.startsWith("//") && eq > 0) {
                String clave = limpia.substring(0, eq).trim();
                if (pendientes.containsKey(clave)) {
                    salida.add(clave + "=" + pendientes.remove(clave));
                    continue;
                }
            }
            salida.add(orig);
        }
        pendientes.forEach((k, v) -> salida.add(k + "=" + v));

        try {
            Files.write(Path.of(ruta), salida, StandardCharsets.UTF_8);
            lineasOriginales = salida;
            // Validar con el cargador oficial del modelo
            ConfiguracionSimulador.cargar(ruta);
            if (recursosM != null) {
                recursosM.setRutaConf(ruta);
                recursosM.registrarEvento("Archivo .conf guardado: " + ruta);
            }
            if (mostrarConfirmacion) {
                JOptionPane.showMessageDialog(this,
                        "Archivo guardado y validado correctamente.",
                        "Configuración guardada", JOptionPane.INFORMATION_MESSAGE);
            }
            return true;
        } catch (IllegalArgumentException | IOException ex) {
            JOptionPane.showMessageDialog(this,
                    "Error al validar o guardar el archivo .conf:\n" + ex.getMessage(),
                    "Error de configuración", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    private void aplicar() {
        detenerEdicionTabla();
        if (modoInicial) {
            String ruta = txtRuta.getText().trim();
            if (ruta.isEmpty()) {
                JOptionPane.showMessageDialog(this,
                        "Debe seleccionar un archivo .conf válido.",
                        "Archivo requerido", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (!guardarArchivo(false)) {
                return;
            }
            try {
                ConfiguracionSimulador cfg = ConfiguracionSimulador.cargar(ruta);
                resultadoInicial = new SeleccionInicial(ruta, cfg);
                dispose();
            } catch (IllegalArgumentException ex) {
                JOptionPane.showMessageDialog(this,
                        "Configuración inválida: " + ex.getMessage(),
                        "Error", JOptionPane.ERROR_MESSAGE);
            }
            return;
        }

        if (recursosM != null) {
            double nuevaVel = Math.round(((Number) spVelocidad.getValue()).doubleValue() * 10.0) / 10.0;
            boolean nuevoTurbo = chkTurbo.isSelected();
            recursosM.velocidad = Math.max(0.1, Math.min(4.0, nuevaVel));
            recursosM.turbo = nuevoTurbo;
            recursosM.registrarEvento(String.format(Locale.US,
                    "Configuración aplicada: velocidad=x%.1f, turbo=%s",
                    recursosM.velocidad, nuevoTurbo ? "ON" : "OFF"));
        }
        dispose();
    }

    private void detenerEdicionTabla() {
        if (tablaConf.isEditing()) {
            tablaConf.getCellEditor().stopCellEditing();
        }
    }
}