
package org.example.gestionacademica2dam;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.BufferedWriter;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class ProcesadorLotes {

    private static final Path RUTA_RAIZ =
            Path.of("gestion_academia_2dam");

    private static final Path RUTA_PROCESADOS =
            RUTA_RAIZ.resolve("procesados");

    private static final Path RUTA_ERRORES =
            RUTA_RAIZ.resolve("errores");

    private static final Path RUTA_INFORMES =
            RUTA_RAIZ.resolve("informes");

    private static final Path RUTA_CENSO =
            RUTA_INFORMES.resolve("calificaciones_2dam.csv");

    private static final Path RUTA_HISTORICO =
            RUTA_INFORMES.resolve("historico_faltas_2dam.dat");

    private static final Path RUTA_ABSENTISMO =
            RUTA_INFORMES.resolve("informe_absentismo_2dam.csv");

    private static final int[] HORAS_TOTALES = {
            120, 120, 100, 80
    };

    private static final String[] MODULOS = {
            "AD", "DI", "PMDM", "PSP"
    };

    // Busca los ZIP pendientes y los inspecciona
    public static void procesarLotes() {
        try {
            Files.createDirectories(RUTA_PROCESADOS);
            Files.createDirectories(RUTA_ERRORES);
        } catch (IOException e) {
            System.out.println(
                    "[ERROR] No se pudieron preparar las carpetas de procesamiento.");
            return;
        }

        Path rutaPendientes = RUTA_RAIZ.resolve("pendientes");

        try (var archivos = Files.list(rutaPendientes)) {

            var lotes = archivos
                    .filter(Files::isRegularFile)
                    .filter(archivo -> archivo.toString()
                            .toLowerCase().endsWith(".zip"))
                    .toList();

            if (lotes.isEmpty()) {
                System.out.println("[INFO] No hay lotes pendientes.");
                return;
            }

            for (Path lote : lotes) {
                inspeccionarLote(lote);
            }

        } catch (IOException e) {

            System.out.println("[ERROR] No se pudieron consultar los lotes.");
            e.printStackTrace();
        }
    }

    // Lee las entradas internas de un ZIP
    private static void inspeccionarLote(Path lote) {

        byte[] notas = null;
        byte[] fichajes = null;

        try (ZipInputStream zis = new ZipInputStream(
                Files.newInputStream(lote))) {

            ZipEntry entrada;

            while ((entrada = zis.getNextEntry()) != null) {

                ByteArrayOutputStream baos = new ByteArrayOutputStream();

                byte[] buffer = new byte[1024];
                int bytesLeidos;

                while ((bytesLeidos = zis.read(buffer)) != -1) {
                    baos.write(buffer, 0, bytesLeidos);
                }

                String nombreEntrada = entrada.getName();

                if (nombreEntrada.equals("volcado_notas_bruto.txt")) {
                    notas = baos.toByteArray();
                }

                if (nombreEntrada.equals("fichajes_bruto.dat")) {
                    fichajes = baos.toByteArray();
                }

                zis.closeEntry();
            }

            // Comprobamos que el ZIP contiene ambas entradas
            if (notas == null || fichajes == null) {
                throw new IOException("Faltan entradas obligatorias en el ZIP.");
            }

            // Comprobamos que el fichero binario no está vacío
            if (fichajes.length == 0) {
                throw new IOException("El fichero binario está vacío.");
            }

            // Cada registro binario ocupa 14 bytes
            if (fichajes.length % 14 != 0) {
                throw new IOException(
                        "El fichero binario no es múltiplo de 14 bytes.");
            }

            // Leemos las notas y creamos el censo de alumnos
            Map<Integer, Alumno> alumnos = leerNotas(notas);

            // Guardamos el censo en el fichero CSV
            guardarCenso(alumnos);
            // Procesamos los fichajes binarios del lote
            procesarFichajes(fichajes);
            // Generamos el informe de absentismo
            generarInformeAbsentismo(alumnos);

            System.out.println();
            System.out.println("[OK] ZIP validado: "
                    + lote.getFileName());

            System.out.println("[INFO] Bytes de notas: "
                    + notas.length);

            System.out.println("[INFO] Bytes de fichajes: "
                    + fichajes.length);

            System.out.println("[INFO] Registros binarios encontrados: "
                    + fichajes.length / 14);

            System.out.println("[INFO] Texto de notas leído correctamente.");

// Archivamos el ZIP después de procesarlo correctamente
            moverLote(lote, RUTA_PROCESADOS);

        } catch (IOException e) {

            System.out.println("[ERROR] No se pudo procesar el lote: "
                    + lote.getFileName());

            System.out.println("[ERROR] " + e.getMessage());

            try {
                // Enviamos el ZIP defectuoso a la carpeta de errores
                moverLote(lote, RUTA_ERRORES);

            } catch (IOException errorMovimiento) {
                System.out.println(
                        "[ERROR] No se pudo mover el lote a errores.");
            }
        }
    }

    // Interpreta las notas del fichero de texto y crea el censo de alumnos
    private static Map<Integer, Alumno> leerNotas(byte[] datos)
            throws IOException {

        Map<Integer, Alumno> alumnos = new LinkedHashMap<>();

        try (var lector = new java.io.BufferedReader(
                new java.io.InputStreamReader(
                        new ByteArrayInputStream(datos),
                        StandardCharsets.UTF_8))) {

            String linea;

            while ((linea = lector.readLine()) != null) {

                linea = linea.trim();

                // Ignoramos líneas vacías, comentarios y encabezados
                if (linea.isEmpty()
                        || linea.startsWith("#")
                        || linea.startsWith("ID|")) {
                    continue;
                }

                String[] campos = linea.split("\\|", -1);

                if (campos.length != 7) {
                    throw new IOException(
                            "Una línea de notas tiene un formato incorrecto.");
                }

                int id = Integer.parseInt(campos[0].trim());
                String nombre = campos[1].trim();
                String grupo = campos[2].trim();

                // Solo incorporamos alumnos de 2DAM
                if (!grupo.equals("2DAM")) {
                    continue;
                }

                double[] notasAlumno = new double[4];

                for (int i = 0; i < 4; i++) {

                    String nota = campos[i + 3].trim();

                    // Un guion equivale a una nota de cero
                    if (nota.equals("-")) {
                        notasAlumno[i] = 0.0;
                    } else {
                        notasAlumno[i] = Double.parseDouble(
                                nota.replace(',', '.'));
                    }
                }

                // Si el ID ya existe, se sustituyen sus notas anteriores
                alumnos.put(id, new Alumno(id, nombre, notasAlumno));
            }

        } catch (NumberFormatException e) {
            throw new IOException(
                    "Se ha encontrado un dato numérico incorrecto en las notas.", e);
        }

        return alumnos;
    }

    // Guarda las notas de los alumnos en un fichero CSV
    private static void guardarCenso(Map<Integer, Alumno> alumnos)
            throws IOException {

        Files.createDirectories(RUTA_INFORMES);

        try (BufferedWriter escritor = Files.newBufferedWriter(
                RUTA_CENSO, StandardCharsets.UTF_8)) {

            // Escribimos la cabecera
            escritor.write("ID;Alumno;AD;DI;PMDM;PSP");
            escritor.newLine();

            // Ordenamos los alumnos por su ID
            var alumnosOrdenados = new java.util.TreeMap<>(alumnos);

            for (Alumno alumno : alumnosOrdenados.values()) {

                escritor.write(String.valueOf(alumno.getId()));
                escritor.write(";");
                escritor.write(alumno.getNombre());

                for (double nota : alumno.getNotas()) {
                    escritor.write(";");
                    escritor.write(String.format(Locale.forLanguageTag("es-ES"),
                            "%.2f", nota));
                }

                escritor.newLine();
            }
        }

        System.out.println("[OK] Censo de alumnos guardado correctamente.");
    }

    // Crea el histórico binario con los 10 alumnos si todavía no existe
    private static void inicializarHistorico() throws IOException {

        Files.createDirectories(RUTA_INFORMES);

        // Si ya existe y tiene el tamaño correcto, conservamos sus datos
        if (Files.exists(RUTA_HISTORICO)
                && Files.size(RUTA_HISTORICO) == 120) {
            return;
        }

        try (var archivo = new java.io.RandomAccessFile(
                RUTA_HISTORICO.toFile(), "rw")) {

            archivo.setLength(0);

            // Cada alumno ocupa 12 bytes: 4 del ID y 8 de las faltas
            for (int id = 1001; id <= 1010; id++) {

                archivo.writeInt(id);

                // Cuatro módulos, cada uno almacenado en un short
                for (int i = 0; i < 4; i++) {
                    archivo.writeShort(0);
                }
            }
        }

        System.out.println("[OK] Histórico binario inicializado (120 bytes).");
    }

    // Acumula las horas de falta de un alumno en el módulo correspondiente
    private static void acumularFalta(int id, int modulo, int horas)
            throws IOException {

        // Comprobamos que el ID pertenece al censo de 2DAM
        if (id < 1001 || id > 1010) {
            return;
        }

        // Comprobamos que el módulo sea válido
        if (modulo < 0 || modulo > 3) {
            throw new IOException("Código de módulo incorrecto.");
        }

        // Calculamos la posición del registro del alumno
        long posicion = (long) (id - 1001) * 12;

        try (var archivo = new java.io.RandomAccessFile(
                RUTA_HISTORICO.toFile(), "rw")) {

            archivo.seek(posicion);

            // Leemos el ID almacenado para comprobar el registro
            int idGuardado = archivo.readInt();

            if (idGuardado != id) {
                throw new IOException("El ID del histórico no coincide.");
            }

            // Nos situamos en las horas del módulo correspondiente
            archivo.seek(posicion + 4 + modulo * 2L);

            short horasActuales = archivo.readShort();
            int nuevoTotal = horasActuales + horas;

            if (nuevoTotal > Short.MAX_VALUE) {
                throw new IOException("Se ha superado el máximo de horas.");
            }

            archivo.seek(posicion + 4 + modulo * 2L);
            archivo.writeShort(nuevoTotal);
        }
    }

    // Lee los fichajes binarios y acumula las faltas de los alumnos de 2DAM
    private static void procesarFichajes(byte[] datos) throws IOException {

        // Comprobamos que el tamaño sea múltiplo de 14 bytes
        if (datos.length == 0 || datos.length % 14 != 0) {
            throw new IOException(
                    "El fichero de fichajes tiene un tamaño incorrecto.");
        }

        // Preparamos el histórico antes de acumular las faltas
        inicializarHistorico();

        try (DataInputStream entrada = new DataInputStream(
                new ByteArrayInputStream(datos))) {

            while (entrada.available() > 0) {

                int id = entrada.readInt();

                // El grupo ocupa exactamente 6 bytes
                byte[] grupoBytes = new byte[6];
                entrada.readFully(grupoBytes);

                String grupo = new String(
                        grupoBytes, StandardCharsets.UTF_8).trim();

                int modulo = entrada.readShort();
                int horas = entrada.readShort();

                // Solo procesamos registros de 2DAM
                if (!grupo.equals("2DAM")) {
                    continue;
                }

                // Comprobamos los datos del registro
                if (modulo < 0 || modulo > 3 || horas < 0) {
                    throw new IOException(
                            "Se ha encontrado un registro de fichajes incorrecto.");
                }

                // Acumulamos las horas en el histórico
                acumularFalta(id, modulo, horas);
            }
        }

        System.out.println("[OK] Fichajes binarios procesados correctamente.");
    }

    // Genera el informe de absentismo de los alumnos de 2DAM
    private static void generarInformeAbsentismo(
            Map<Integer, Alumno> alumnos) throws IOException {

        Files.createDirectories(RUTA_INFORMES);

        try (BufferedWriter escritor = Files.newBufferedWriter(
                RUTA_ABSENTISMO, StandardCharsets.UTF_8)) {

            // Escribimos el BOM para que Excel reconozca correctamente UTF-8
            escritor.write('\uFEFF');

            // Escribimos la cabecera del informe
            escritor.write(
                    "ID;Alumno;Modulo;Horas_Totales;Horas_Falta;Porcentaje;Estado");
            escritor.newLine();

            try (var archivo = new java.io.RandomAccessFile(
                    RUTA_HISTORICO.toFile(), "r")) {

                // Recorremos los diez alumnos del histórico
                for (int id = 1001; id <= 1010; id++) {

                    long posicion = (long) (id - 1001) * 12;
                    archivo.seek(posicion);

                    int idGuardado = archivo.readInt();

                    if (idGuardado != id) {
                        throw new IOException(
                                "El ID del histórico no coincide con el esperado.");
                    }

                    Alumno alumno = alumnos.get(id);

                    if (alumno == null) {
                        continue;
                    }

                    // Leemos las faltas de los cuatro módulos
                    for (int modulo = 0; modulo < 4; modulo++) {

                        int horasFalta = archivo.readShort();
                        int horasTotales = HORAS_TOTALES[modulo];

                        // No incluimos módulos sin faltas acumuladas
                        if (horasFalta == 0) {
                            continue;
                        }

                        double porcentaje =
                                horasFalta * 100.0 / horasTotales;

                        String estado = porcentaje > 20.0
                                ? "PERDIDA_EC" : "NORMAL";

                        escritor.write(id + ";");
                        escritor.write(alumno.getNombre() + ";");
                        escritor.write(MODULOS[modulo] + ";");
                        escritor.write(horasTotales + ";");
                        escritor.write(horasFalta + ";");
                        escritor.write(String.format(
                                Locale.forLanguageTag("es-ES"),
                                "%.2f%%", porcentaje));
                        escritor.write(";" + estado);
                        escritor.newLine();
                    }
                }
            }
        }

        System.out.println(
                "[OK] Informe de absentismo generado correctamente.");
    }

    // Mueve un lote ZIP a la carpeta indicada
    private static void moverLote(Path lote, Path destino)
            throws IOException {

        Files.createDirectories(destino);

        Path nuevoDestino = destino.resolve(lote.getFileName());

        Files.move(lote, nuevoDestino,
                StandardCopyOption.REPLACE_EXISTING);

        System.out.println("[INFO] Lote archivado en: "
                + nuevoDestino);
    }

    // Consulta el expediente académico de un alumno mediante su ID
    public static void consultarExpediente(
            int id, Map<Integer, Alumno> alumnos) throws IOException {

        Alumno alumno = alumnos.get(id);

        if (alumno == null) {
            System.out.println("[ERROR] No existe ningún alumno con ese ID.");
            return;
        }

        // Comprobamos que existe el histórico de faltas
        if (!Files.exists(RUTA_HISTORICO)) {
            System.out.println("[ERROR] No existe el histórico de faltas.");
            return;
        }

        // Calculamos la posición del registro del alumno
        long posicion = (long) (id - 1001) * 12;

        try (var archivo = new java.io.RandomAccessFile(
                RUTA_HISTORICO.toFile(), "r")) {

            archivo.seek(posicion);

            int idGuardado = archivo.readInt();

            if (idGuardado != id) {
                throw new IOException("El ID del histórico no coincide.");
            }

            System.out.println();
            System.out.println("----------------------------------------------");
            System.out.println("       EXPEDIENTE ACADÉMICO (2º DAM)");
            System.out.println("ID: " + id + " | Nombre: " + alumno.getNombre());

            for (int modulo = 0; modulo < 4; modulo++) {

                double nota = alumno.getNotas()[modulo];
                int horasFalta = archivo.readShort();
                int horasTotales = HORAS_TOTALES[modulo];

                double porcentaje =
                        horasFalta * 100.0 / horasTotales;

                String estado = porcentaje > 20.0
                        ? "PERDIDA_EC" : "NORMAL";

                System.out.printf(
                        Locale.forLanguageTag("es-ES"),
                        "%-5s: Nota = %.2f | Faltas = %d/%d h (%.2f%%) [%s]%n",
                        MODULOS[modulo],
                        nota,
                        horasFalta,
                        horasTotales,
                        porcentaje,
                        estado
                );
            }

            System.out.println("----------------------------------------------");
        }
    }

    // Carga el censo de alumnos desde el fichero CSV
    public static Map<Integer, Alumno> cargarCenso() throws IOException {

        Map<Integer, Alumno> alumnos = new LinkedHashMap<>();

        if (!Files.exists(RUTA_CENSO)) {
            return alumnos;
        }

        try (var lector = Files.newBufferedReader(
                RUTA_CENSO, StandardCharsets.UTF_8)) {

            String linea;

            // Saltamos la cabecera
            lector.readLine();

            while ((linea = lector.readLine()) != null) {

                String[] campos = linea.split(";", -1);

                if (campos.length != 6) {
                    continue;
                }

                int id = Integer.parseInt(campos[0].trim());
                String nombre = campos[1].trim();

                double[] notas = new double[4];

                for (int i = 0; i < 4; i++) {
                    notas[i] = Double.parseDouble(
                            campos[i + 2].trim().replace(',', '.'));
                }

                alumnos.put(id, new Alumno(id, nombre, notas));
            }
        }

        return alumnos;
    }
}
