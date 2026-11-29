package modelo;

import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

// Buffer acotado implementado con Semaphore (fair=true para orden FIFO y evitar inanición).
// Comparte contrato con BufferGenerico para usarse tanto en recursos locales como remotos (TCP).
public class BufferSemaforo {
    private final String nombre;
    private final int capacidadM;
    private final Semaphore semaforo;
    private final AtomicInteger ocupados = new AtomicInteger(0);
    private final AtomicInteger esperando = new AtomicInteger(0);
    private final Thread[] lugares;
    private final Object lockLugares = new Object();

    public BufferSemaforo(String nombre, int capacidadM) {
        if (capacidadM < 1) {
            throw new IllegalArgumentException("Capacidad inválida para " + nombre + ": " + capacidadM);
        }
        this.nombre = nombre;
        this.capacidadM = capacidadM;
        this.semaforo = new Semaphore(capacidadM, true);
        this.lugares = new Thread[capacidadM];
    }

    // Operación GUARDAR (bloqueante con semáforo equitativo)
    public void entrar() throws InterruptedException {
        esperando.incrementAndGet();
        try {
            semaforo.acquire();
        } finally {
            esperando.decrementAndGet();
        }
        ocupados.incrementAndGet();
        registrarLugar(Thread.currentThread());
    }

    // Intento sin bloqueo (ideal para reservas de cupo vía TCP)
    public boolean intentarEntrar() {
        if (!semaforo.tryAcquire()) {
            return false;
        }
        ocupados.incrementAndGet();
        registrarLugar(Thread.currentThread());
        return true;
    }

    // Operación SACAR (libera permiso sin exceder la capacidad máxima)
    public void salir() {
        while (true) {
            int actual = ocupados.get();
            if (actual <= 0) {
                return;
            }
            if (ocupados.compareAndSet(actual, actual - 1)) {
                liberarLugar(Thread.currentThread());
                semaforo.release();
                return;
            }
        }
    }

    private void registrarLugar(Thread t) {
        synchronized (lockLugares) {
            for (int i = 0; i < lugares.length; i++) {
                if (lugares[i] == null) {
                    lugares[i] = t;
                    return;
                }
            }
        }
    }

    private void liberarLugar(Thread t) {
        synchronized (lockLugares) {
            for (int i = 0; i < lugares.length; i++) {
                if (lugares[i] == t) {
                    lugares[i] = null;
                    return;
                }
            }
            // Si la liberación proviene de otro hilo trabajador (ej. petición TCP),
            // limpia el primer slot ocupado para no retener referencias obsoletas.
            for (int i = 0; i < lugares.length; i++) {
                if (lugares[i] != null) {
                    lugares[i] = null;
                    return;
                }
            }
        }
    }

    // Lugar (slot) que ocupa el hilo dentro del buffer, o -1 si no tiene.
    public int lugarDe(Thread t) {
        synchronized (lockLugares) {
            for (int i = 0; i < lugares.length; i++) {
                if (lugares[i] == t) {
                    return i;
                }
            }
            return -1;
        }
    }

    public int getOcupados() { return ocupados.get(); }
    public int getEsperando() { return esperando.get(); }
    public int getDisponibles() { return semaforo.availablePermits(); }
    public int getCapacidadM() { return capacidadM; }
    public String getNombre() { return nombre; }
}