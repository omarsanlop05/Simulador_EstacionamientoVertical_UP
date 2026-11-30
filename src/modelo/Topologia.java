package modelo;

import java.util.List;

public final class Topologia {
    private final long version;
    private final int pisoEntrada;
    private final List<Integer> pisosActivos;

    public Topologia(long version, int pisoEntrada, List<Integer> pisosActivos) {
        this.version = version;
        this.pisoEntrada = pisoEntrada;
        this.pisosActivos = pisosActivos.stream().distinct().sorted().toList();
    }

    public long getVersion() { return version; }
    public int getPisoEntrada() { return pisoEntrada; }
    public List<Integer> getPisosActivos() { return pisosActivos; }
    public int getUltimoPiso() { return pisosActivos.isEmpty() ? 0 : pisosActivos.get(pisosActivos.size() - 1); }

    public int siguientePiso(int piso) {
        for (int activo : pisosActivos) {
            if (activo > piso) {
                return activo;
            }
        }
        return 0;
    }

    public int pisoAnterior(int piso) {
        for (int i = pisosActivos.size() - 1; i >= 0; i--) {
            int activo = pisosActivos.get(i);
            if (activo < piso) {
                return activo;
            }
        }
        return 0;
    }

    public String aTexto() {
        int ultimo = getUltimoPiso();
        String ids = String.join(",", pisosActivos.stream().map(String::valueOf).toList());
        return version + ";" + pisoEntrada + ";" + ultimo + ";" + ids;
    }

    public static Topologia desdeTexto(String texto) {
        String[] partes = texto.split(";", -1);
        if (partes.length != 4) {
            throw new IllegalArgumentException("Topología inválida");
        }
        long version = Long.parseLong(partes[0]);
        int entrada = Integer.parseInt(partes[1]);
        int ultimo = Integer.parseInt(partes[2]);
        List<Integer> ids = partes[3].isBlank()
                ? List.of()
                : java.util.Arrays.stream(partes[3].split(","))
                        .map(Integer::parseInt)
                        .toList();
        Topologia topologia = new Topologia(version, entrada, ids);
        if (topologia.getUltimoPiso() != ultimo) {
            throw new IllegalArgumentException("Último piso inconsistente en topología");
        }
        return topologia;
    }
}
