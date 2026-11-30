package modelo;

import java.util.ArrayList;
import java.util.List;

// Fotografía del estado de un piso: la construye cada proceso piso (FotoPiso)
// y la replica el maestro a la interfaz (formato P;...|A;...|A;...).
public class Escena {
    public int piso, pisos, mCu, mCb, mEw, mCn;
    public int qOcup, qCap, aforoOcup, aforoCap;
    public int x1p, x1a, x1w, x2p, x2a, x2w;
    public int ewEsp, mzEsp;
    public int ewOcup, mzOcup, cnOcup, cnCap;

    // Estado del elevador físico (piso 0 = Universidad, 1..N = Estacionamiento)
    public int pisoElevador = 0;
    public boolean puertasElevadorAbiertas = false;
    public int dirElevador = 0; // -1 bajando hacia 0, 0 detenido, +1 subiendo hacia N
    public int cabinaOcup = 0;
    public int cabinaCap = 0;

    public final List<Ag> agentes = new ArrayList<>();

    // Un agente de la escena (incluye ocultos y finalizados; la tabla los necesita).
    public static class Ag {
        public String id = "", tipo = "", hilo = "", estado = "", fase = "";
        public boolean saliendo;
        public int estanciaMs;
        public String forma = "-";          // - oculto, V vehículo, P persona, G guardia
        public double x, y, vx = -1, vy = -1;
        public int cu = -1, cb = -1, ew = -1, cn = -1, q = -1, mz = -1;
        public String ubicacion = "", retiene = "";
    }

    // ---- Geometría del piso (coordenadas lógicas del lienzo 1000x600) ----
    public static final int W = 1000, H = 600;
    public static final int PISO_X = 120, PISO_W = 870;
    public static final int CARRIL_Y0 = 160, CARRIL_Y1 = 300, CARRIL_CY = 230;
    public static final int X1_X = 200, X2_X = 870, XW = 50;

    public static int filasCu(int nCu) { return (nCu + 1) / 2; } // cajones arriba
    public static int anchoColCu(int nCu) { return Math.min(56, 600 / Math.max(1, filasCu(nCu))); }

    // Cajón s: arriba si s < T, abajo si no; devuelve {x, y, w, h}.
    public static int[] cajon(int nCu, int s) {
        int t = filasCu(nCu), colW = anchoColCu(nCu);
        int col = s < t ? s : s - t;
        int y = s < t ? 30 : 320;
        return new int[]{262 + col * colW, y, colW - 6, 110};
    }

    public static int[] rectMz(int nCu, int s) {
        int[] c = cajon(nCu, s);
        return new int[]{c[0], s < filasCu(nCu) ? 165 : 255, c[2], 40};
    }

    public static int[] posQ(int q) { return new int[]{140 + (q % 2) * 30, 180 + (q / 2) * 25}; }
    public static int[] posCb(int b) { return new int[]{160 + (b % 2) * 60, 345 + (b / 2) * 32}; }
    public static int[] posEw(int e) { return new int[]{700 + e * 24, 480}; }
    public static int[] posGuardia(int g) { return new int[]{140 + (g % 4) * 22, 40 + (g / 4) * 22}; }
    public static int[] posCn(int c) { return new int[]{140 + c * 16, 120}; }
    public static int[] posCabina(int k) { return new int[]{905 + (k % 3) * 20, 360 + (k / 3) * 20}; }

    // ---- Serialización ----
    public String aTexto() {
        StringBuilder sb = new StringBuilder();
        sb.append("P;").append(piso).append(';').append(pisos).append(';')
                .append(mCu).append(';').append(mCb).append(';')
                .append(mEw).append(';').append(mCn).append(';').append(qOcup).append(';').append(qCap).append(';')
                .append(x1p).append(';').append(x1a).append(';').append(x1w).append(';')
                .append(x2p).append(';').append(x2a).append(';').append(x2w).append(';')
                .append(ewEsp).append(';').append(mzEsp).append(';')
                .append(aforoOcup).append(';').append(aforoCap).append(';')
                .append(pisoElevador).append(';').append(puertasElevadorAbiertas ? 1 : 0).append(';')
                .append(dirElevador).append(';').append(cabinaOcup).append(';').append(cabinaCap)
                .append(';').append(ewOcup).append(';').append(mzOcup)
                .append(';').append(cnOcup).append(';').append(cnCap);
        for (Ag a : agentes) {
            sb.append("|A;").append(limpio(a.id)).append(';').append(limpio(a.tipo)).append(';')
                    .append(limpio(a.hilo)).append(';').append(limpio(a.estado)).append(';')
                    .append(a.estanciaMs).append(';').append(limpio(a.fase)).append(';')
                    .append(a.saliendo ? 1 : 0).append(';').append(a.forma).append(';')
                    .append(num(a.x)).append(';').append(num(a.y)).append(';')
                    .append(num(a.vx)).append(';').append(num(a.vy)).append(';')
                    .append(a.cu).append(';').append(a.cb).append(';').append(a.ew).append(';')
                    .append(a.cn).append(';').append(a.q).append(';').append(a.mz).append(';')
                    .append(limpio(a.ubicacion)).append(';').append(limpio(a.retiene));
        }
        return sb.toString();
    }

    public static Escena desdeTexto(String texto) {
        Escena e = new Escena();
        if (texto == null || texto.isEmpty()) {
            return e;
        }
        for (String rec : texto.split("\\|", -1)) {
            String[] f = rec.split(";", -1);
            if (f.length == 0) {
                continue;
            }
            if (f[0].equals("P") && f.length >= 19) {
                e.piso = ent(f[1]); e.pisos = ent(f[2]);
                e.mCu = ent(f[3]); e.mCb = ent(f[4]); e.mEw = ent(f[5]); e.mCn = ent(f[6]);
                e.qOcup = ent(f[7]); e.qCap = ent(f[8]);
                e.x1p = ent(f[9]); e.x1a = ent(f[10]); e.x1w = ent(f[11]);
                e.x2p = ent(f[12]); e.x2a = ent(f[13]); e.x2w = ent(f[14]);
                e.ewEsp = ent(f[15]); e.mzEsp = ent(f[16]);
                e.aforoOcup = ent(f[17]); e.aforoCap = ent(f[18]);
                if (f.length >= 28) {
                    e.ewOcup = ent(f[24]);
                    e.mzOcup = ent(f[25]);
                    e.cnOcup = ent(f[26]);
                    e.cnCap = ent(f[27]);
                }
                if (f.length >= 24) {
                    e.pisoElevador = ent(f[19]);
                    e.puertasElevadorAbiertas = "1".equals(f[20]);
                    e.dirElevador = ent(f[21]);
                    e.cabinaOcup = ent(f[22]);
                    e.cabinaCap = ent(f[23]);
                }
                
            } else if (f[0].equals("A") && f.length >= 21) {
                Ag a = new Ag();
                a.id = f[1]; a.tipo = f[2]; a.hilo = f[3]; a.estado = f[4];
                a.estanciaMs = ent(f[5]); a.fase = f[6]; a.saliendo = "1".equals(f[7]);
                a.forma = f[8];
                a.x = dec(f[9]); a.y = dec(f[10]); a.vx = dec(f[11]); a.vy = dec(f[12]);
                a.cu = ent(f[13]); a.cb = ent(f[14]); a.ew = ent(f[15]); a.cn = ent(f[16]);
                a.q = ent(f[17]); a.mz = ent(f[18]);
                a.ubicacion = f[19]; a.retiene = f[20];
                e.agentes.add(a);
            }
        }
        return e;
    }

    // El texto no admite los separadores del protocolo ni ':' del prefijo TCP.
    private static String limpio(String s) {
        return s == null ? "" : s.replace('|', ' ').replace(';', ' ').replace('#', ' ').replace(':', ' ');
    }

    private static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((int) v) : String.valueOf(v);
    }

    private static int ent(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static double dec(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}