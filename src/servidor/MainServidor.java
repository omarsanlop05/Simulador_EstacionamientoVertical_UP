package servidor;

import modelo.ConfiguracionSimulador;
import modelo.Escena;

import javax.swing.*;
import java.awt.*;

// Punto de entrada del sistema maestro (host).
// Uso: java servidor.MainServidor <archivo.conf>
public class MainServidor {
    public static void main(String[] args) {
        ConfiguracionSimulador cfg;
        try {
            if (args.length < 1) {
                throw new IllegalArgumentException("uso: java servidor.MainServidor <archivo.conf>");
            }
            cfg = ConfiguracionSimulador.cargar(args[0]);
        } catch (IllegalArgumentException e) {
            System.err.println("Error de configuración: " + e.getMessage());
            System.exit(1);
            return;
        }

        RecursosMaestro recursosM = new RecursosMaestro(cfg);
        ServidorMaestroTCP servidor = new ServidorMaestroTCP("Maestro-TCP", cfg.puertoMaestro, recursosM);
        new Thread(servidor, "ServidorMaestro").start();

        if (!GraphicsEnvironment.isHeadless()) {
            SwingUtilities.invokeLater(() -> new DashboardMaestro(recursosM, cfg.puertoMaestro).setVisible(true));
        } else {
            System.out.println("Maestro escuchando en puerto " + cfg.puertoMaestro);
            // Resumen por consola cada 2 s (modo pruebas sin interfaz)
            Thread resumen = new Thread(() -> {
                while (true) {
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException e) {
                        return;
                    }
                    for (Escena e : recursosM.getEscenas().values()) {
                        long fin = e.agentes.stream()
                                .filter(a -> "FINALIZADO".equals(a.estado)).count();
                        int cu = 0, cb = 0;
                        for (Escena.Ag a : e.agentes) {
                            if (a.cu >= 0) cu++;
                            if (a.cb >= 0) cb++;
                        }
                        System.out.printf("[Maestro] piso %d: agentes=%d finalizados=%d cu=%d/%d cb=%d/%d aforo=%d/%d%n",
                                e.piso, e.agentes.size(), fin, cu, e.mCu, cb, e.mCb,
                                e.aforoOcup, e.aforoCap);
                    }
                }
            }, "Resumen-Maestro");
            resumen.setDaemon(true);
            resumen.start();
        }
    }
}
