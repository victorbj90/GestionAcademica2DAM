package org.example.gestionacademica2dam;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class GeneradorDatosPrueba {

    private static final Path RUTA_RAIZ = Path.of("gestion_academia_2dam");

    // Datos de notas que se incluirán en el ZIP
    private static final String[] NOTAS = {
            "ID|NOMBRE_APELLIDOS|GRUPO|AD|DI|PMDM|PSP",
            "1011|Carlos Ruiz|1DAM|8.0|7.5|6.0|9.0",
            "1001|María José Núñez|2DAM|6.0|7,0|5.0|5,0",
            "1001|María José Núñez|2DAM|7.5|8,25|6.0|5,5",
            "1002|Iñaki Peña|2DAM|6.0|5.5|-|7.0",
            "1003|Lucía Gómez|2DAM|6.5|6.0|5.0|5,5",
            "1004|Ángel Martín|2DAM|8.5|9.0|7,75|8.25",
            "1005|陈雨桐|2DAM|5.0|5.25|6.5|5.0",
            "1006|Raúl Castaño|2DAM|3.75|4.5|6.0|5.0",
            "1007|Beatriz Muñoz|2DAM|9.25|8.75|9.5|9.0",
            "1008|Óscar Ibáñez|2DAM|6.5|-|5.5|6.0",
            "1009|Nerea Alarcón|2DAM|7.0|7.5|8.0|6.75",
            "1010|Adrián Vázquez|2DAM|5.5|6.0|4.0|5.25",
            "1012|Elena Soto|2ASIR|9.0|8.5|7.5|8.0"
    };

    // Registros binarios: ID, grupo, módulo y horas
    private static final int[][] FICHAJES_SEMANA1 = {
            {1001, 0, 6},
            {1011, 1, 10},
            {1002, 2, 22},
            {1003, 3, 18},
            {1004, 1, 4},
            {1005, 0, 12},
            {1012, 0, 14},
            {1006, 2, 25},
            {1007, 3, 2},
            {1008, 1, 15},
            {1009, 0, 9},
            {1010, 3, 16}
    };

    private static final int[][] FICHAJES_SEMANA2 = {
            {1001, 0, 5},
            {1011, 2, 5},
            {1002, 1, 6},
            {1003, 3, 4},
            {1004, 1, 4},
            {1005, 0, 15},
            {1012, 1, 7},
            {1006, 2, 3},
            {1007, 3, 2},
            {1008, 1, 10},
            {1009, 2, 8},
            {1010, 3, 2}
    };

    // Genera el siguiente lote semanal
    public static void generarLote() {

        try {

            int semana = obtenerSiguienteSemana();

            Path rutaPendientes = RUTA_RAIZ.resolve("pendientes");

            Path rutaZip = rutaPendientes.resolve(
                    "lote_2dam_semana" + semana + ".zip");

            try (ZipOutputStream zos = new ZipOutputStream(
                    Files.newOutputStream(rutaZip))) {

                // Primera entrada: notas en texto UTF-8
                ZipEntry entradaNotas = new ZipEntry(
                        "volcado_notas_bruto.txt");

                zos.putNextEntry(entradaNotas);

                String contenidoNotas = String.join("\n", NOTAS) + "\n";

                zos.write(contenidoNotas.getBytes(StandardCharsets.UTF_8));

                zos.closeEntry();

                // Segunda entrada: fichajes binarios
                ZipEntry entradaFichajes = new ZipEntry(
                        "fichajes_bruto.dat");

                zos.putNextEntry(entradaFichajes);

                int[][] fichajes = (semana == 1)
                        ? FICHAJES_SEMANA1
                        : FICHAJES_SEMANA2;

                byte[] datosBinarios = crearDatosBinarios(fichajes);

                zos.write(datosBinarios);

                zos.closeEntry();
            }
            System.out.println("[OK] Lote generado correctamente en:");
            System.out.println(rutaZip);
        } catch (IOException e) {
            System.out.println("[ERROR] No se pudo generar el lote.");
            e.printStackTrace();
        }
    }

    // Calcula la siguiente semana inspeccionando los directorios
    private static int obtenerSiguienteSemana() throws IOException {
        String[] directorios = {"pendientes", "procesados", "errores"};
        int semanaMayor = 0;

        for (String directorio : directorios) {
            Path ruta = RUTA_RAIZ.resolve(directorio);

            try (var archivos = Files.list(ruta)) {
                semanaMayor = Math.max(semanaMayor,
                        archivos
                                .map(path -> path.getFileName().toString())
                                .filter(nombre -> nombre.startsWith("lote_2dam_semana"))
                                .mapToInt(GeneradorDatosPrueba::extraerNumeroSemana)
                                .max()
                                .orElse(0));
            }
        }
        return semanaMayor + 1;
    }

    // Extrae el número de semana del nombre del ZIP
    private static int extraerNumeroSemana(String nombre) {

        try {
            String numero = nombre
                    .replace("lote_2dam_semana", "")
                    .replace(".zip", "");
            return Integer.parseInt(numero);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // Convierte los registros en datos binarios de 14 bytes
    private static byte[] crearDatosBinarios(int[][] registros)
            throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        try (DataOutputStream dos = new DataOutputStream(baos)) {
            for (int[] registro : registros) {
                int id = registro[0];
                int modulo = registro[1];
                int horas = registro[2];

                dos.writeInt(id);

                // Campo de grupo fijo de 6 bytes
                byte[] grupo = String.format("%-6s", "2DAM")
                        .getBytes(StandardCharsets.UTF_8);

                dos.write(grupo);

                dos.writeShort(modulo);
                dos.writeShort(horas);
            }
        }
        return baos.toByteArray();
    }
}
