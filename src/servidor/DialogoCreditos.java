package servidor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.File;
import java.net.URL;

// Diálogo modal con los créditos institucionales y del equipo de desarrollo.
public class DialogoCreditos extends JDialog {
    private static final Color COLOR_GUINDA = new Color(123, 30, 58);
    private static final Color COLOR_DORADO = new Color(197, 155, 39);

    public DialogoCreditos(Frame owner) {
        super(owner, "Créditos - Simulador de Estacionamiento Vertical UP", true);
        setResizable(false);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel raiz = new JPanel(new BorderLayout(0, 12));
        raiz.setBackground(Color.WHITE);
        raiz.setBorder(new EmptyBorder(18, 24, 16, 24));

        // Encabezado con logo y datos institucionales
        JPanel cabecera = new JPanel();
        cabecera.setLayout(new BoxLayout(cabecera, BoxLayout.Y_AXIS));
        cabecera.setBackground(Color.WHITE);

        JLabel lblLogo = crearEtiquetaLogo();
        lblLogo.setAlignmentX(Component.CENTER_ALIGNMENT);
        cabecera.add(lblLogo);
        cabecera.add(Box.createVerticalStrut(10));

        JLabel lblUni = new JLabel("Universidad Panamericana");
        lblUni.setFont(new Font("SansSerif", Font.BOLD, 18));
        lblUni.setForeground(COLOR_GUINDA);
        lblUni.setAlignmentX(Component.CENTER_ALIGNMENT);
        cabecera.add(lblUni);

        JLabel lblCarrera = new JLabel("Ingeniería en Sistemas y Gráficas Computacionales");
        lblCarrera.setFont(new Font("SansSerif", Font.PLAIN, 13));
        lblCarrera.setForeground(new Color(60, 60, 60));
        lblCarrera.setAlignmentX(Component.CENTER_ALIGNMENT);
        cabecera.add(lblCarrera);

        JLabel lblMateria = new JLabel("Fundamentos de Programación en Paralelo");
        lblMateria.setFont(new Font("SansSerif", Font.ITALIC, 12));
        lblMateria.setForeground(new Color(90, 90, 90));
        lblMateria.setAlignmentX(Component.CENTER_ALIGNMENT);
        cabecera.add(lblMateria);

        cabecera.add(Box.createVerticalStrut(10));
        JSeparator sep = new JSeparator();
        sep.setForeground(COLOR_DORADO);
        sep.setMaximumSize(new Dimension(440, 2));
        cabecera.add(sep);
        raiz.add(cabecera, BorderLayout.NORTH);

        // Cuerpo con proyecto, integrantes, profesor y fecha
        JPanel cuerpo = new JPanel();
        cuerpo.setLayout(new BoxLayout(cuerpo, BoxLayout.Y_AXIS));
        cuerpo.setBackground(Color.WHITE);
        cuerpo.setBorder(new EmptyBorder(4, 8, 4, 8));

        JLabel lblProyecto = new JLabel("Proyecto Final: Simulador de Estacionamiento Vertical UP");
        lblProyecto.setFont(new Font("SansSerif", Font.BOLD, 14));
        lblProyecto.setAlignmentX(Component.CENTER_ALIGNMENT);
        cuerpo.add(lblProyecto);
        cuerpo.add(Box.createVerticalStrut(12));

        JPanel tarjetaIntegrantes = new JPanel();
        tarjetaIntegrantes.setLayout(new BoxLayout(tarjetaIntegrantes, BoxLayout.Y_AXIS));
        tarjetaIntegrantes.setBackground(new Color(248, 248, 250));
        tarjetaIntegrantes.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(220, 220, 226)),
                new EmptyBorder(10, 18, 10, 18)));
        tarjetaIntegrantes.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblTitInt = new JLabel("Integrantes del equipo");
        lblTitInt.setFont(new Font("SansSerif", Font.BOLD, 13));
        lblTitInt.setForeground(COLOR_GUINDA);
        lblTitInt.setAlignmentX(Component.CENTER_ALIGNMENT);
        tarjetaIntegrantes.add(lblTitInt);
        tarjetaIntegrantes.add(Box.createVerticalStrut(6));

        String[] integrantes = {
                "Donovan Eliam Aguilar Díaz",
                "Álvaro Gallo Cruz",
                "Omar Alejandro Sánchez López",
                "Bruno Sánchez Padilla"
        };
        for (String nombre : integrantes) {
            JLabel lbl = new JLabel("• " + nombre);
            lbl.setFont(new Font("SansSerif", Font.PLAIN, 13));
            lbl.setAlignmentX(Component.CENTER_ALIGNMENT);
            tarjetaIntegrantes.add(lbl);
            tarjetaIntegrantes.add(Box.createVerticalStrut(2));
        }
        cuerpo.add(tarjetaIntegrantes);
        cuerpo.add(Box.createVerticalStrut(12));

        JLabel lblProf = new JLabel("Profesor: Dr. Juan Carlos López Pimentel");
        lblProf.setFont(new Font("SansSerif", Font.BOLD, 13));
        lblProf.setAlignmentX(Component.CENTER_ALIGNMENT);
        cuerpo.add(lblProf);
        cuerpo.add(Box.createVerticalStrut(4));

        JLabel lblFecha = new JLabel("Fecha de entrega: 30 de Noviembre del 2026");
        lblFecha.setFont(new Font("SansSerif", Font.PLAIN, 12));
        lblFecha.setForeground(new Color(80, 80, 80));
        lblFecha.setAlignmentX(Component.CENTER_ALIGNMENT);
        cuerpo.add(lblFecha);

        raiz.add(cuerpo, BorderLayout.CENTER);

        // Botón cerrar
        JPanel pie = new JPanel(new FlowLayout(FlowLayout.CENTER));
        pie.setBackground(Color.WHITE);
        JButton btnCerrar = new JButton("Cerrar");
        btnCerrar.setPreferredSize(new Dimension(110, 30));
        btnCerrar.addActionListener(e -> dispose());
        pie.add(btnCerrar);
        raiz.add(pie, BorderLayout.SOUTH);

        setContentPane(raiz);
        getRootPane().setDefaultButton(btnCerrar);
        pack();
        setMinimumSize(new Dimension(470, getHeight()));
        setLocationRelativeTo(owner);
    }

    private JLabel crearEtiquetaLogo() {
        ImageIcon icono = cargarLogo();
        if (icono != null) {
            return new JLabel(icono);
        }
        JLabel respaldo = new JLabel("UP", SwingConstants.CENTER);
        respaldo.setOpaque(true);
        respaldo.setBackground(COLOR_GUINDA);
        respaldo.setForeground(Color.WHITE);
        respaldo.setFont(new Font("Serif", Font.BOLD, 26));
        respaldo.setPreferredSize(new Dimension(74, 74));
        respaldo.setMaximumSize(new Dimension(74, 74));
        respaldo.setBorder(BorderFactory.createLineBorder(COLOR_DORADO, 2));
        return respaldo;
    }

    private ImageIcon cargarLogo() {
        String[] rutas = {
                "resources/universidad-panamericana.png",
                "src/resources/universidad-panamericana.png",
                "../resources/universidad-panamericana.png"
        };
        Image img = null;
        for (String ruta : rutas) {
            File f = new File(ruta);
            if (f.isFile()) {
                img = new ImageIcon(f.getAbsolutePath()).getImage();
                break;
            }
        }
        if (img == null) {
            URL url = getClass().getResource("/universidad-panamericana.png");
            if (url == null) {
                url = getClass().getResource("/resources/universidad-panamericana.png");
            }
            if (url != null) {
                img = new ImageIcon(url).getImage();
            }
        }
        if (img == null || img.getWidth(null) <= 0 || img.getHeight(null) <= 0) {
            return null;
        }
        int maxH = 84;
        int w = img.getWidth(null);
        int h = img.getHeight(null);
        int nuevoW = Math.max(1, (int) Math.round(w * (maxH / (double) h)));
        Image escalada = img.getScaledInstance(nuevoW, maxH, Image.SCALE_SMOOTH);
        return new ImageIcon(escalada);
    }
}