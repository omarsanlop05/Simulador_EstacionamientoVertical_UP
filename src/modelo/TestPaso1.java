package modelo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class TestPaso1 {
    public static void main(String[] args) throws Exception {
        // 1. Persistencia y validación de ConfiguracionSimulador
        ConfiguracionSimulador cfg = ConfiguracionSimulador.cargar("simulador.conf");
        cfg.numAutos = 20;
        cfg.timerPuertasElevador = 1800;
        cfg.velocidad = 2.5;
        String tmp = "simulador_test_paso1.conf";
        cfg.guardar(tmp);

        ConfiguracionSimulador recargada = ConfiguracionSimulador.cargar(tmp);
        if (recargada.numAutos != 20 || recargada.timerPuertasElevador != 1800
                || Math.abs(recargada.velocidad - 2.5) > 0.001) {
            throw new AssertionError("Fallo al guardar/recargar configuracion");
        }
        Files.deleteIfExists(Path.of(tmp));
        System.out.println("[OK] ConfiguracionSimulador cargar/guardar/validar");

        // 2. Concurrencia de BufferSemaforo (cap=2, 6 hilos)
        BufferSemaforo buf = new BufferSemaforo("PruebaSem", 2);
        AtomicInteger maxConcurrentes = new AtomicInteger(0);
        AtomicInteger activos = new AtomicInteger(0);
        CountDownLatch fin = new CountDownLatch(6);
        for (int i = 0; i < 6; i++) {
            new Thread(() -> {
                try {
                    buf.entrar();
                    int a = activos.incrementAndGet();
                    maxConcurrentes.accumulateAndGet(a, Math::max);
                    if (buf.lugarDe(Thread.currentThread()) < 0) {
                        throw new AssertionError("Hilo sin slot asignado");
                    }
                    Thread.sleep(80);
                    activos.decrementAndGet();
                    buf.salir();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    fin.countDown();
                }
            }).start();
        }
        fin.await();
        if (maxConcurrentes.get() > 2 || buf.getOcupados() != 0 || buf.getDisponibles() != 2) {
            throw new AssertionError("Fallo de concurrencia en BufferSemaforo");
        }
        // Prueba de liberación desde otro hilo (patrón TCP)
        if (!buf.intentarEntrar() || !buf.intentarEntrar() || buf.intentarEntrar()) {
            throw new AssertionError("Fallo intentarEntrar en BufferSemaforo");
        }
        Thread otro = new Thread(() -> { buf.salir(); buf.salir(); buf.salir(); }); // 3 salidas sobre 2 entradas
        otro.start();
        otro.join();
        if (buf.getOcupados() != 0 || buf.getDisponibles() != 2) {
            throw new AssertionError("Fallo liberación cross-thread en BufferSemaforo");
        }
        System.out.println("[OK] BufferSemaforo (local + cross-thread TCP)");

        // 3. Serialización Escena (con campos nuevos del elevador)
        Escena e = new Escena();
        e.piso = 1; e.pisos = 2; e.pisoElevador = 2; e.puertasElevadorAbiertas = true;
        e.dirElevador = -1; e.cabinaOcup = 2; e.cabinaCap = 4;
        Escena e2 = Escena.desdeTexto(e.aTexto());
        if (e2.pisoElevador != 2 || !e2.puertasElevadorAbiertas || e2.dirElevador != -1
                || e2.cabinaOcup != 2 || e2.cabinaCap != 4) {
            throw new AssertionError("Fallo serialización Escena");
        }
        System.out.println("[OK] Escena serialización elevador: " + e.aTexto());

        // 4. Nuevos estados BPMN
        System.out.println("[OK] Estados nuevos: "
                + EstadoBPMN.ESPERANDO_CRUCE_PEATON + " | "
                + EstadoBPMN.CRUZANDO_CASETA_PEATONAL + " | "
                + EstadoBPMN.ESPERANDO_PUERTAS_ELEVADOR);
    }
}