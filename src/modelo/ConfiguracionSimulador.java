package modelo;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

// Configuración de la simulación, leída y guardada en un archivo clave=valor
// (simulador.conf) compartido por el maestro y los procesos piso.
public class ConfiguracionSimulador {
    // Capacidades máximas (n) - Constantes del sistema
    public static final int MAX_AUTOS = 350;
    public static final int MAX_PEATONES = 400;
    public static final int MAX_CICLISTAS = 330;
    public static final int MAX_GUARDIAS = 50;

    public static final int MIN_CUBICULOS_AUTO_PISO = 10;
    public static final int MAX_CUBICULOS_AUTO_PISO = 20; // n para Cu
    public static final int MIN_CUBICULOS_BICI_PISO = 5;
    public static final int MAX_CUBICULOS_BICI_PISO = 10; // n para Cb
    public static final int MAX_CALLE_PISO = 10;          // n para Q
    public static final int MAX_CRUCE_PEATONAL = 8;       // n para Xp
    public static final int MAX_ESPERA_ELEVADOR = 12;     // n para Ew
    public static final int MAX_CABINA_ELEVADOR = 6;      // n para Ec
    public static final int MAX_CONOS = 5;                // n para Cn

    // Edificio y agentes
    public int pisos = 1;
    public int numAutos = 14;
    public int numPeatones = 4;
    public int numCiclistas = 3;
    public int numGuardias = 1;

    // Buffers por piso (m <= n)
    public int mCubiculosAuto = 10;
    public int mCubiculosBici = 5;
    public int mCallePiso = 3;
    public int mCrucePeatonal = 2;
    public int mEsperaElevador = 3;
    public int mCabinaElevador = 2;   // global: la usa el maestro
    public int mConos = 1;

    // Timers (en milisegundos)
    public int timerCaseta = 1000;
    public int timerCirculacion = 1500;
    public int timerEstacionar = 1500;
    public int timerCruce = 1000;
    public int tElevador = 2500;
    public int timerPuertasElevador = 1500;
    public int timerConoGuardia = 5000;
    public int estanciaMin = 5000;
    public int estanciaMax = 12000;

    // Velocidad de simulación; el maestro publica el factor efectivo (x1 o x4).
    public double velocidad = 1.0;
    public volatile double factor = 1.0;

    // Red TCP (Comportamiento Distribuido)
    public String hostMaestro = "127.0.0.1";
    public int puertoMaestro = 5050;

    // Carga un archivo clave=valor; las claves ausentes conservan su default.
    public static ConfiguracionSimulador cargar(String ruta) {
        ConfiguracionSimulador c = new ConfiguracionSimulador();
        Map<String, Consumer<String>> claves = Map.ofEntries(
                Map.entry("host", v -> c.hostMaestro = v),
                Map.entry("puerto", v -> c.puertoMaestro = entero(v, 1, 65535, "puerto")),
                Map.entry("pisos", v -> c.pisos = entero(v, 1, Integer.MAX_VALUE, "pisos")),
                Map.entry("cubiculos_auto", v -> c.mCubiculosAuto = entero(v,
                        MIN_CUBICULOS_AUTO_PISO, MAX_CUBICULOS_AUTO_PISO, "cubiculos_auto")),
                Map.entry("cubiculos_bici", v -> c.mCubiculosBici = entero(v,
                        MIN_CUBICULOS_BICI_PISO, MAX_CUBICULOS_BICI_PISO, "cubiculos_bici")),
                Map.entry("calle", v -> c.mCallePiso = entero(v, 1, MAX_CALLE_PISO, "calle")),
                Map.entry("cruce", v -> c.mCrucePeatonal = entero(v, 1, MAX_CRUCE_PEATONAL, "cruce")),
                Map.entry("espera_elevador", v -> c.mEsperaElevador = entero(v, 1, MAX_ESPERA_ELEVADOR, "espera_elevador")),
                Map.entry("cabina_elevador", v -> c.mCabinaElevador = entero(v, 1, MAX_CABINA_ELEVADOR, "cabina_elevador")),
                Map.entry("conos", v -> c.mConos = entero(v, 1, MAX_CONOS, "conos")),
                Map.entry("autos", v -> c.numAutos = entero(v, 0, MAX_AUTOS, "autos")),
                Map.entry("bicis", v -> c.numCiclistas = entero(v, 0, MAX_CICLISTAS, "bicis")),
                Map.entry("peatones", v -> c.numPeatones = entero(v, 0, MAX_PEATONES, "peatones")),
                Map.entry("guardias", v -> c.numGuardias = entero(v, 0, MAX_GUARDIAS, "guardias")),
                Map.entry("guardias_por_piso", v -> c.numGuardias = entero(v, 0, MAX_GUARDIAS, "guardias_por_piso")),
                Map.entry("t_caseta", v -> c.timerCaseta = entero(v, 0, "t_caseta")),
                Map.entry("t_circulacion", v -> c.timerCirculacion = entero(v, 0, "t_circulacion")),
                Map.entry("t_estacionar", v -> c.timerEstacionar = entero(v, 0, "t_estacionar")),
                Map.entry("t_cruce", v -> c.timerCruce = entero(v, 0, "t_cruce")),
                Map.entry("t_elevador", v -> c.tElevador = entero(v, 0, "t_elevador")),
                Map.entry("t_puertas_elevador", v -> c.timerPuertasElevador = entero(v, 0, "t_puertas_elevador")),
                Map.entry("t_cono", v -> c.timerConoGuardia = entero(v, 0, "t_cono")),
                Map.entry("estancia_min", v -> c.estanciaMin = entero(v, 0, "estancia_min")),
                Map.entry("estancia_max", v -> c.estanciaMax = entero(v, 0, "estancia_max")),
                Map.entry("velocidad", v -> c.velocidad = doble(v, 0.1, 4.0, "velocidad"))
        );
        int n = 0;
        try (BufferedReader br = Files.newBufferedReader(Path.of(ruta), StandardCharsets.UTF_8)) {
            for (String linea; (linea = br.readLine()) != null; ) {
                n++;
                int com = linea.indexOf('#');
                if (com >= 0) {
                    linea = linea.substring(0, com);
                }
                linea = linea.trim();
                if (linea.isEmpty()) {
                    continue;
                }
                int eq = linea.indexOf('=');
                String clave = (eq < 0 ? linea : linea.substring(0, eq)).trim();
                String valor = eq < 0 ? "" : linea.substring(eq + 1).trim();
                Consumer<String> accion = claves.get(clave);
                try {
                    if (accion == null) {
                        throw new IllegalArgumentException("clave desconocida '" + clave + "'");
                    }
                    accion.accept(valor);
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("simulador.conf línea " + n + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("simulador.conf: no se puede leer '" + ruta + "'");
        }
        c.validar();
        c.factor = c.velocidad;
        return c;
    }

    // Valida todos los parámetros antes de iniciar o guardar la configuración.
    public void validar() {
        if (hostMaestro == null || hostMaestro.trim().isEmpty()) {
            throw new IllegalArgumentException("host no puede estar vacío");
        }
        rango(puertoMaestro, 1, 65535, "puerto");
        rango(pisos, 1, Integer.MAX_VALUE, "pisos");
        rango(mCubiculosAuto, MIN_CUBICULOS_AUTO_PISO, MAX_CUBICULOS_AUTO_PISO, "cubiculos_auto");
        rango(mCubiculosBici, MIN_CUBICULOS_BICI_PISO, MAX_CUBICULOS_BICI_PISO, "cubiculos_bici");
        rango(mCallePiso, 1, MAX_CALLE_PISO, "calle");
        rango(mCrucePeatonal, 1, MAX_CRUCE_PEATONAL, "cruce");
        rango(mEsperaElevador, 1, MAX_ESPERA_ELEVADOR, "espera_elevador");
        rango(mCabinaElevador, 1, MAX_CABINA_ELEVADOR, "cabina_elevador");
        rango(mConos, 1, MAX_CONOS, "conos");
        rango(numAutos, 0, MAX_AUTOS, "autos");
        rango(numCiclistas, 0, MAX_CICLISTAS, "bicis");
        rango(numPeatones, 0, MAX_PEATONES, "peatones");
        rango(numGuardias, 0, MAX_GUARDIAS, "guardias");
        rango(timerCaseta, 0, Integer.MAX_VALUE, "t_caseta");
        rango(timerCirculacion, 0, Integer.MAX_VALUE, "t_circulacion");
        rango(timerEstacionar, 0, Integer.MAX_VALUE, "t_estacionar");
        rango(timerCruce, 0, Integer.MAX_VALUE, "t_cruce");
        rango(tElevador, 0, Integer.MAX_VALUE, "t_elevador");
        rango(timerPuertasElevador, 0, Integer.MAX_VALUE, "t_puertas_elevador");
        rango(timerConoGuardia, 0, Integer.MAX_VALUE, "t_cono");
        rango(estanciaMin, 0, Integer.MAX_VALUE, "estancia_min");
        rango(estanciaMax, 0, Integer.MAX_VALUE, "estancia_max");
        if (estanciaMax < estanciaMin) {
            throw new IllegalArgumentException("estancia_max (" + estanciaMax
                    + ") debe ser >= estancia_min (" + estanciaMin + ")");
        }
        if (velocidad < 0.1 || velocidad > 4.0) {
            throw new IllegalArgumentException("velocidad: " + velocidad + " fuera de rango [0.1, 4.0]");
        }
    }

    // Guarda la configuración validada en el archivo simulador.conf.
    public void guardar(String ruta) throws IOException {
        validar();
        this.factor = this.velocidad;
        try (BufferedWriter bw = Files.newBufferedWriter(Path.of(ruta), StandardCharsets.UTF_8)) {
            bw.write("# Red\n");
            bw.write("host=" + hostMaestro.trim() + "\n");
            bw.write("puerto=" + puertoMaestro + "\n");
            bw.write("# Edificio\n");
            bw.write("pisos=" + pisos + "\n");
            bw.write("cubiculos_auto=" + mCubiculosAuto + "       # 10-20 por piso\n");
            bw.write("cubiculos_bici=" + mCubiculosBici + "        # 5-10 por piso\n");
            bw.write("calle=" + mCallePiso + "                 # Q\n");
            bw.write("cruce=" + mCrucePeatonal + "                 # Xp por cruce\n");
            bw.write("espera_elevador=" + mEsperaElevador + "       # Ew\n");
            bw.write("cabina_elevador=" + mCabinaElevador + "       # Ec (global, maestro)\n");
            bw.write("conos=" + mConos + "                 # Cn por piso\n");
            bw.write("# Agentes (entran por el piso 1; guardias se mueven entre pisos 1..N)\n");
            bw.write("autos=" + numAutos + "\n");
            bw.write("bicis=" + numCiclistas + "\n");
            bw.write("peatones=" + numPeatones + "\n");
            bw.write("guardias=" + numGuardias + "\n");
            bw.write("# Tiempos (ms)\n");
            bw.write("t_caseta=" + timerCaseta + "\n");
            bw.write("t_circulacion=" + timerCirculacion + "\n");
            bw.write("t_estacionar=" + timerEstacionar + "\n");
            bw.write("t_cruce=" + timerCruce + "\n");
            bw.write("t_elevador=" + tElevador + "\n");
            bw.write("t_puertas_elevador=" + timerPuertasElevador + "\n");
            bw.write("t_cono=" + timerConoGuardia + "\n");
            bw.write("estancia_min=" + estanciaMin + "\n");
            bw.write("estancia_max=" + estanciaMax + "\n");
            bw.write(String.format(Locale.US, "velocidad=%.2f           # 0.1-4.0%n", velocidad));
        }
    }

    private static void rango(int n, int min, int max, String clave) {
        if (n < min || n > max) {
            throw new IllegalArgumentException(clave + ": " + n + " fuera de rango [" + min + ", "
                    + (max == Integer.MAX_VALUE ? "∞" : max) + "]");
        }
    }

    private static int entero(String v, int min, String clave) {
        return entero(v, min, Integer.MAX_VALUE, clave);
    }

    private static int entero(String v, int min, int max, String clave) {
        int n;
        try {
            n = Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(clave + ": '" + v + "' no es un número entero");
        }
        rango(n, min, max, clave);
        return n;
    }

    private static double doble(String v, double min, double max, String clave) {
        double d;
        try {
            d = Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(clave + ": '" + v + "' no es un número");
        }
        if (d < min || d > max) {
            throw new IllegalArgumentException(clave + ": " + d + " fuera de rango [" + min + ", " + max + "]");
        }
        return d;
    }
}