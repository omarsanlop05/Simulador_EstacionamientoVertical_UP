package modelo;

public class BufferGenerico {
    private final String nombre;
    private final int capacidadM;
    private int ocupados = 0;
    private int esperando = 0;
    private final Thread[] lugares;

    public BufferGenerico(String nombre, int capacidadM) {
        this.nombre = nombre;
        this.capacidadM = capacidadM;
        this.lugares = new Thread[capacidadM];
    }

    // Operación GUARDAR (evento azul BPMN)
    public synchronized void entrar() throws InterruptedException {
        esperando++;
        try {
            while (ocupados >= capacidadM) {
                wait();
            }
            ocupados++;
            registrarLugar();
        } finally {
            esperando--;
        }
    }

    // Intento sin bloqueo (consulta de cupo remota vía TCP)
    public synchronized boolean intentarEntrar() {
        if (ocupados >= capacidadM) {
            return false;
        }
        ocupados++;
        registrarLugar();
        return true;
    }

    // Operación SACAR (evento naranja con apóstrofe BPMN)
    public synchronized void salir() {
        for (int i = 0; i < lugares.length; i++) {
            if (lugares[i] == Thread.currentThread()) {
                lugares[i] = null;
                break;
            }
        }
        if (ocupados > 0) {
            ocupados--;
            notifyAll();
        }
    }

    public synchronized int liberar(int cantidad) {
        int liberados = Math.min(Math.max(cantidad, 0), ocupados);
        int pendientes = liberados;
        for (int i = 0; i < lugares.length && pendientes > 0; i++) {
            if (lugares[i] != null) {
                lugares[i] = null;
                pendientes--;
            }
        }
        ocupados -= liberados;
        if (liberados > 0) {
            notifyAll();
        }
        return liberados;
    }

    private void registrarLugar() {
        for (int i = 0; i < lugares.length; i++) {
            if (lugares[i] == null) {
                lugares[i] = Thread.currentThread();
                break;
            }
        }
    }

    // Lugar (slot) que ocupa el hilo dentro del buffer, o -1 si no tiene.
    public synchronized int lugarDe(Thread t) {
        for (int i = 0; i < lugares.length; i++) {
            if (lugares[i] == t) {
                return i;
            }
        }
        return -1;
    }

    public synchronized int getOcupados() { return ocupados; }
    public synchronized int getEsperando() { return esperando; }
    public int getCapacidadM() { return capacidadM; }
    public String getNombre() { return nombre; }
}