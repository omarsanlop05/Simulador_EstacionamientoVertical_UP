package servidor;

import modelo.ConfiguracionSimulador;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public class ControladorElevador implements Runnable {
    private static final class Viaje {
        private final int propietario;
        private final int origen;
        private final int destino;
        private boolean abordo;

        private Viaje(int propietario, int origen, int destino) {
            this.propietario = propietario;
            this.origen = origen;
            this.destino = destino;
        }
    }

    private final RecursosMaestro recursosM;
    private final ConfiguracionSimulador cfg;
    private final Object lock = new Object();
    private final Map<String, Viaje> viajes = new HashMap<>();

    private volatile int pisoActual = 0;
    private volatile boolean puertasAbiertas;
    private volatile int direccion;

    public ControladorElevador(RecursosMaestro recursosM, ConfiguracionSimulador cfg) {
        this.recursosM = recursosM;
        this.cfg = cfg;
    }

    public int getPisoActual() { return pisoActual; }
    public boolean isPuertasAbiertas() { return puertasAbiertas; }
    public int getDireccion() { return direccion; }

    public int getOcupados() {
        synchronized (lock) {
            return (int) viajes.values().stream().filter(v -> v.abordo).count();
        }
    }

    public int getCapacidad() { return cfg.mCabinaElevador; }

    public String intentarAbordar(int propietario, String idViaje, int origen, int destino, boolean yaLlamo) {
        synchronized (lock) {
            if (!recursosM.pisoActivo(propietario)
                    || (origen != 0 && !recursosM.pisoActivo(origen))
                    || (destino != 0 && !recursosM.pisoActivo(destino))) {
                return "CANCELADO";
            }
            Viaje viaje = viajes.get(idViaje);
            if (viaje == null) {
                if (yaLlamo) {
                    return "CANCELADO";
                }
                viaje = new Viaje(propietario, origen, destino);
                viajes.put(idViaje, viaje);
                lock.notifyAll();
            } else if (viaje.propietario != propietario || viaje.origen != origen || viaje.destino != destino) {
                return "CANCELADO";
            }
            if (!viaje.abordo && pisoActual == origen && puertasAbiertas
                    && ocupadosInterno() < cfg.mCabinaElevador) {
                if (!recursosM.ecCabinaElevador.intentarEntrar()) {
                    return "ESPERAR";
                }
                viaje.abordo = true;
                return "OK";
            }
            return "ESPERAR";
        }
    }

    public String intentarDescender(int propietario, String idViaje, int destino) {
        synchronized (lock) {
            Viaje viaje = viajes.get(idViaje);
            if (viaje == null || viaje.propietario != propietario || viaje.destino != destino || !viaje.abordo) {
                return "CANCELADO";
            }
            if (destino != 0 && !recursosM.pisoActivo(destino)) {
                retirarViaje(idViaje, viaje);
                return "CANCELADO";
            }
            if (pisoActual != destino || !puertasAbiertas) {
                return "VIAJANDO";
            }
            retirarViaje(idViaje, viaje);
            return "OK";
        }
    }

    public void cancelar(String idViaje) {
        synchronized (lock) {
            Viaje viaje = viajes.get(idViaje);
            if (viaje != null) {
                retirarViaje(idViaje, viaje);
            }
        }
    }

    public void desconectarPiso(int piso) {
        synchronized (lock) {
            viajes.entrySet().removeIf(entry -> {
                Viaje viaje = entry.getValue();
                if (viaje.propietario != piso && viaje.origen != piso && viaje.destino != piso) {
                    return false;
                }
                if (viaje.abordo) {
                    recursosM.ecCabinaElevador.liberar(1);
                }
                return true;
            });
            lock.notifyAll();
        }
    }

    @Override
    public void run() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                boolean abrir;
                synchronized (lock) {
                    if (viajes.isEmpty()) {
                        direccion = 0;
                        puertasAbiertas = false;
                        lock.wait(200);
                        continue;
                    }
                    abrir = debeAbrir();
                    if (abrir) {
                        puertasAbiertas = true;
                    } else {
                        puertasAbiertas = false;
                        direccion = calcularSiguienteDireccion();
                        if (direccion == 0) {
                            lock.wait(200);
                            continue;
                        }
                    }
                }

                if (abrir) {
                    dormirVirtual(cfg.timerPuertasElevador);
                    synchronized (lock) {
                        puertasAbiertas = false;
                        lock.notifyAll();
                    }
                } else {
                    dormirVirtual(cfg.tElevador);
                    synchronized (lock) {
                        pisoActual += direccion;
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private int ocupadosInterno() {
        return (int) viajes.values().stream().filter(v -> v.abordo).count();
    }

    private boolean debeAbrir() {
        if (viajes.values().stream().anyMatch(v -> v.abordo && v.destino == pisoActual)) {
            return true;
        }
        return ocupadosInterno() < cfg.mCabinaElevador
                && viajes.values().stream().anyMatch(v -> !v.abordo && v.origen == pisoActual);
    }

    private int calcularSiguienteDireccion() {
        boolean arriba = viajes.values().stream().anyMatch(v ->
                (v.abordo ? v.destino : v.origen) > pisoActual);
        boolean abajo = viajes.values().stream().anyMatch(v ->
                (v.abordo ? v.destino : v.origen) < pisoActual);
        if (direccion > 0 && arriba) return 1;
        if (direccion < 0 && abajo) return -1;
        if (arriba) return 1;
        if (abajo) return -1;
        return 0;
    }

    private void retirarViaje(String idViaje, Viaje viaje) {
        if (viajes.remove(idViaje, viaje) && viaje.abordo) {
            recursosM.ecCabinaElevador.liberar(1);
        }
        lock.notifyAll();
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
