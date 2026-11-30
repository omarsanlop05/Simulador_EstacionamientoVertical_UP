package servidor;

import modelo.ConfiguracionSimulador;
import java.util.*;

public class ControladorElevador implements Runnable {
    private final RecursosMaestro recursosM;
    private final ConfiguracionSimulador cfg;
    private final Object lock = new Object();

    // Llamadas pendientes por piso (piso -> cantidad de agentes esperando)
    private final Map<Integer, Integer> llamadasPorPiso = new HashMap<>();
    // Destinos de los pasajeros actualmente dentro de la cabina
    private final List<Integer> destinosCabina = new ArrayList<>();

    private volatile int pisoActual = 0;          // 0 = Universidad, 1..N = Estacionamiento
    private volatile boolean puertasAbiertas = false;
    private volatile int direccion = 0;           // -1 bajando a 0, 0 detenido, +1 subiendo a N

    public ControladorElevador(RecursosMaestro recursosM, ConfiguracionSimulador cfg) {
        this.recursosM = recursosM;
        this.cfg = cfg;
    }

    public int getPisoActual() { return pisoActual; }
    public boolean isPuertasAbiertas() { return puertasAbiertas; }
    public int getDireccion() { return direccion; }
    public int getOcupados() { synchronized (lock) { return destinosCabina.size(); } }
    public int getCapacidad() { return cfg.mCabinaElevador; }

    // Intento no bloqueante de abordar: registra llamada si no puede subir aún
    public boolean intentarAbordar(int origen, int destino, boolean yaLlamo) {
        synchronized (lock) {
            if (!yaLlamo) {
                llamadasPorPiso.merge(origen, 1, Integer::sum);
                lock.notifyAll();
            }
            if (pisoActual == origen && puertasAbiertas && destinosCabina.size() < cfg.mCabinaElevador) {
                int esp = llamadasPorPiso.getOrDefault(origen, 0);
                if (esp <= 1) llamadasPorPiso.remove(origen);
                else llamadasPorPiso.put(origen, esp - 1);

                destinosCabina.add(destino);
                recursosM.ecCabinaElevador.intentarEntrar();
                return true;
            }
            return false;
        }
    }

    // Intento no bloqueante de descender en el piso destino
    public boolean intentarDescender(int destino) {
        synchronized (lock) {
            if (pisoActual == destino && puertasAbiertas) {
                destinosCabina.remove(Integer.valueOf(destino));
                recursosM.ecCabinaElevador.salir();
                return true;
            }
            return false;
        }
    }

    // Limpieza si un hilo agente es interrumpido
    public void cancelar(int origen, int destino, boolean enCabina) {
        synchronized (lock) {
            if (enCabina) {
                if (destinosCabina.remove(Integer.valueOf(destino))) {
                    recursosM.ecCabinaElevador.salir();
                }
            } else {
                int esp = llamadasPorPiso.getOrDefault(origen, 0);
                if (esp <= 1) llamadasPorPiso.remove(origen);
                else llamadasPorPiso.put(origen, esp - 1);
            }
        }
    }

    @Override
    public void run() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                int accion; // 0 = esperar, 1 = abrir puertas aquí, 2 = moverse
                synchronized (lock) {
                    if (destinosCabina.isEmpty() && llamadasPorPiso.isEmpty()) {
                        direccion = 0;
                        puertasAbiertas = false;
                        lock.wait(200);
                        continue;
                    }
                    boolean alguienBaja = destinosCabina.contains(pisoActual);
                    boolean alguienSube = llamadasPorPiso.getOrDefault(pisoActual, 0) > 0
                            && destinosCabina.size() < cfg.mCabinaElevador;

                    if (alguienBaja || alguienSube) {
                        accion = 1;
                    } else {
                        direccion = calcularSiguienteDireccion();
                        accion = 2;
                    }
                }

                if (accion == 1) {
                    puertasAbiertas = true;
                    dormirVirtual(cfg.timerPuertasElevador); // Ventana para bajar y subir en grupo
                    puertasAbiertas = false;
                } else {
                    dormirVirtual(cfg.tElevador); // Traslado entre pisos
                    synchronized (lock) {
                        pisoActual += direccion;
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private int calcularSiguienteDireccion() {
        int maxPiso = Math.max(1, recursosM.getPisosRegistrados());
        if (direccion == 0) direccion = 1;

        boolean hayArriba = destinosCabina.stream().anyMatch(d -> d > pisoActual)
                || llamadasPorPiso.keySet().stream().anyMatch(p -> p > pisoActual);
        boolean hayAbajo = destinosCabina.stream().anyMatch(d -> d < pisoActual)
                || llamadasPorPiso.keySet().stream().anyMatch(p -> p < pisoActual);

        if (direccion > 0) {
            return (hayArriba && pisoActual < maxPiso) ? 1 : -1;
        } else {
            return (hayAbajo && pisoActual > 0) ? -1 : 1;
        }
    }

    private void dormirVirtual(int ms) throws InterruptedException {
        double restante = Math.max(1, ms);
        while (restante > 0) {
            if (recursosM.isPausado()) {
                Thread.sleep(50);
                continue;
            }
            double f = recursosM.factor() > 0 ? recursosM.factor() : 1.0;
            long paso = Math.min(50L, Math.max(1L, Math.round(restante / f)));
            long t0 = System.nanoTime();
            Thread.sleep(paso);
            restante -= ((System.nanoTime() - t0) / 1_000_000.0) * f;
        }
    }
}