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

    // Datos de notas que se incluirán en el ZIP
    private static final String[] NOTAS = {
            "# EXPORTACION AULA VIRTUAL - CENSO 2DAM (10 ALUMNOS) + OTROS GRUPOS",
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

    // Registro de fichaje: ID, grupo, módulo y horas de falta
    private record Fichaje(int id, String grupo, int modulo, int horas) {
    }

    // Fichajes de la semana 1 (Anexo II, tabla 2.2)
    private static final Fichaje[] FICHAJES_SEMANA1 = {
            new Fichaje(1001, "2DAM", 0, 6),
            new Fichaje(1011, "1DAM", 1, 10),
            new Fichaje(1002, "2DAM", 2, 22),
            new Fichaje(1003, "2DAM", 3, 18),
            new Fichaje(1004, "2DAM", 1, 4),
            new Fichaje(1005, "2DAM", 0, 12),
            new Fichaje(1012, "2ASIR", 0, 14),
            new Fichaje(1006, "2DAM", 2, 25),
            new Fichaje(1007, "2DAM", 3, 2),
            new Fichaje(1008, "2DAM", 1, 15),
            new Fichaje(1009, "2DAM", 0, 9),
            new Fichaje(1010, "2DAM", 3, 16)
    };

    // Fichajes de la semana 2 y posteriores (Anexo I, sesión 2)
    private static final Fichaje[] FICHAJES_SEMANA2 = {
            new Fichaje(1001, "2DAM", 0, 5),
            new Fichaje(1011, "1DAM", 2, 5),
            new Fichaje(1002, "2DAM", 1, 6),
            new Fichaje(1003, "2DAM", 3, 4),
            new Fichaje(1004, "2DAM", 1, 4),
            new Fichaje(1005, "2DAM", 0, 15),
            new Fichaje(1006, "2DAM", 2, 3),
            new Fichaje(1007, "2DAM", 3, 2),
            new Fichaje(1008, "2DAM", 1, 10),
            new Fichaje(1009, "2DAM", 2, 8),
            new Fichaje(1010, "2DAM", 3, 2),
            new Fichaje(1012, "2ASIR", 1, 7)
    };

    // Genera el siguiente lote semanal
    public static void generarLote() {

        try {

            int semana = obtenerSiguienteSemana();

            Path rutaPendientes = Rutas.PENDIENTES;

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

                Fichaje[] fichajes = (semana == 1)
                        ? FICHAJES_SEMANA1
                        : FICHAJES_SEMANA2;

                byte[] datosBinarios = crearDatosBinarios(fichajes);

                zos.write(datosBinarios);

                zos.closeEntry();
            }
            System.out.println("[OK] Lote generado correctamente en:");
            System.out.println(Rutas.mostrar(rutaZip));
        } catch (IOException e) {
            System.out.println("[ERROR] No se pudo generar el lote.");
            e.printStackTrace();
        }
    }

    // Calcula la siguiente semana inspeccionando los directorios
    private static int obtenerSiguienteSemana() throws IOException {
        Path[] directorios = {Rutas.PENDIENTES, Rutas.PROCESADOS, Rutas.ERRORES};
        int semanaMayor = 0;

        for (Path ruta : directorios) {
            Files.createDirectories(ruta);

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
    private static byte[] crearDatosBinarios(Fichaje[] registros)
            throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        try (DataOutputStream dos = new DataOutputStream(baos)) {
            for (Fichaje registro : registros) {
                dos.writeInt(registro.id());

                // Campo de grupo fijo de 6 bytes rellenado con espacios
                byte[] grupo = String.format("%-6s", registro.grupo())
                        .getBytes(StandardCharsets.UTF_8);

                dos.write(grupo);

                dos.writeShort(registro.modulo());
                dos.writeShort(registro.horas());
            }
        }
        return baos.toByteArray();
    }
}
