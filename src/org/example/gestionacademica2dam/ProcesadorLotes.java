
package org.example.gestionacademica2dam;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

public class ProcesadorLotes {

    private static final Path RUTA_PROCESADOS = Rutas.PROCESADOS;
    private static final Path RUTA_ERRORES = Rutas.ERRORES;
    private static final Path RUTA_INFORMES = Rutas.INFORMES;
    private static final Path RUTA_CENSO = Rutas.CENSO;
    private static final Path RUTA_HISTORICO = Rutas.HISTORICO;
    private static final Path RUTA_ABSENTISMO = Rutas.ABSENTISMO;

    // Formato numérico español (coma decimal)
    static final Locale ES = Locale.forLanguageTag("es-ES");

    // Porcentaje de faltas a partir del cual se pierde la evaluación continua
    static final double UMBRAL_PERDIDA_EC = 20.0;

    private static final String SEPARADOR = "-".repeat(70);

    static final int[] HORAS_TOTALES = {
            120, 120, 100, 80
    };

    static final String[] MODULOS = {
            "AD", "DI", "PMDM", "PSP"
    };

    // Tamaño fijo de cada registro de fichajes_bruto.dat
    private static final int BYTES_REGISTRO = 14;

    // Rango de IDs del histórico binario (10 alumnos de 2DAM)
    private static final int ID_MIN = 1001;
    private static final int ID_MAX = 1010;

    // Error de validación de un lote: el mensaje se muestra en consola
    // y el motivo se anota en los logs
    private static class LoteInvalidoException extends Exception {

        private final String motivoLog;

        LoteInvalidoException(String mensaje) {
            this(mensaje, mensaje);
        }

        LoteInvalidoException(String mensaje, String motivoLog) {
            super(mensaje);
            this.motivoLog = motivoLog;
        }

        String getMotivoLog() {
            return motivoLog;
        }
    }

    // Fichaje ya validado de un alumno de 2DAM
    private record Falta(int id, int modulo, int horas) {
    }

    // Contenido de un lote ya leído y validado en memoria
    private record LoteValidado(Map<Integer, Alumno> alumnos,
                                List<Falta> faltas,
                                int descartados) {
    }

    // Consume todos los ZIP de /pendientes/ por orden de nombre
    public static void procesarLotes() {
        try {
            Files.createDirectories(Rutas.PENDIENTES);
            Files.createDirectories(RUTA_PROCESADOS);
            Files.createDirectories(RUTA_ERRORES);
        } catch (IOException e) {
            System.out.println(
                    "[ERROR] No se pudieron preparar las carpetas de procesamiento.");
            return;
        }

        List<Path> lotes;

        try (Stream<Path> archivos = Files.list(Rutas.PENDIENTES)) {
            lotes = archivos
                    .filter(Files::isRegularFile)
                    .filter(archivo -> archivo.getFileName().toString()
                            .toLowerCase().endsWith(".zip"))
                    .sorted(Comparator.comparing(
                            archivo -> archivo.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            System.out.println("[ERROR] No se pudieron consultar los lotes.");
            return;
        }

        if (lotes.isEmpty()) {
            System.out.println("[INFO] No hay lotes pendientes en /pendientes/.");
            return;
        }

        // Partimos del censo ya consolidado para no perder alumnos
        Map<Integer, Alumno> censo;

        try {
            censo = cargarCenso();
        } catch (IOException | NumberFormatException e) {
            censo = new LinkedHashMap<>();
        }

        int procesados = 0;
        int enErrores = 0;

        for (Path lote : lotes) {
            String nombre = lote.getFileName().toString();

            try {
                // 1. Leemos y validamos todo el lote en memoria
                LoteValidado datos = leerLote(lote);

                // 2. Solo si es válido, acumulamos sus faltas en el histórico
                inicializarHistorico();
                acumularFaltas(datos.faltas());
                censo.putAll(datos.alumnos());

                System.out.println("[OK] Lote procesado: " + nombre
                        + " (Registros de otros grupos descartados: "
                        + datos.descartados() + ")");

                Path destino = moverLote(lote, RUTA_PROCESADOS);
                System.out.println("[OK] Lote archivado en: "
                        + Rutas.mostrar(destino));
                procesados++;

                RegistroEtl.lotes(Level.INFO, "Lote procesado correctamente: "
                        + nombre + " -> /procesados/");

                if (datos.descartados() > 0) {
                    RegistroEtl.lotes(Level.WARNING,
                            "Registros descartados por ciclo distinto a 2DAM en "
                                    + nombre + ": " + datos.descartados());
                }

            } catch (LoteInvalidoException e) {
                System.out.println("[ERROR] " + e.getMessage()
                        + ", movido a /errores/: " + nombre);
                enErrores += enviarAErrores(lote);

                RegistroEtl.lotes(Level.SEVERE, "Lote movido a /errores/ ("
                        + nombre + "): " + e.getMotivoLog());

            } catch (IOException e) {
                System.out.println("[ERROR] No se pudo procesar el lote ("
                        + e.getMessage() + "), movido a /errores/: " + nombre);
                enErrores += enviarAErrores(lote);

                RegistroEtl.lotes(Level.SEVERE, "Lote movido a /errores/ ("
                        + nombre + "): " + e.getMessage());
            }
        }

        // Los informes se regeneran una sola vez, al final del consumo
        if (procesados > 0) {
            try {
                guardarCenso(censo);
                System.out.println("[OK] Censo consolidado guardado en: "
                        + Rutas.mostrar(RUTA_CENSO));

                System.out.println("[OK] Histórico binario actualizado (in-place): "
                        + Rutas.mostrar(RUTA_HISTORICO));

                generarInformeAbsentismo(censo);
                System.out.println("[OK] Informe de asistencia generado: "
                        + Rutas.mostrar(RUTA_ABSENTISMO));

            } catch (IOException e) {
                System.out.println("[ERROR] No se pudieron generar los informes: "
                        + e.getMessage());
            }
        }

        System.out.println("Resumen consumo: " + procesados
                + " lote(s) procesado(s) | " + enErrores
                + " lote(s) movido(s) a /errores/.");
    }

    // Mueve un lote defectuoso a /errores/ y devuelve 1 si se ha movido
    private static int enviarAErrores(Path lote) {
        try {
            moverLote(lote, RUTA_ERRORES);
            return 1;
        } catch (IOException e) {
            System.out.println("[ERROR] No se pudo mover a /errores/: "
                    + lote.getFileName());
            return 0;
        }
    }

    // Lee un ZIP completo y valida sus dos entradas sin tocar el disco
    private static LoteValidado leerLote(Path lote)
            throws IOException, LoteInvalidoException {

        if (Files.size(lote) == 0) {
            throw new LoteInvalidoException("Lote vacío (0 bytes)",
                    "archivo físicamente vacío (0 bytes)");
        }

        byte[] notas = null;
        byte[] fichajes = null;

        // El flujo del ZIP se cierra aquí, antes de mover el fichero
        try (ZipInputStream zis = new ZipInputStream(
                Files.newInputStream(lote))) {

            ZipEntry entrada;

            while ((entrada = zis.getNextEntry()) != null) {

                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int bytesLeidos;

                while ((bytesLeidos = zis.read(buffer)) != -1) {
                    baos.write(buffer, 0, bytesLeidos);
                }

                if (entrada.getName().equals("volcado_notas_bruto.txt")) {
                    notas = baos.toByteArray();
                } else if (entrada.getName().equals("fichajes_bruto.dat")) {
                    fichajes = baos.toByteArray();
                }

                zis.closeEntry();
            }
        } catch (ZipException e) {
            throw new LoteInvalidoException("ZIP ilegible o dañado");
        }

        if (notas == null || fichajes == null) {
            throw new LoteInvalidoException(
                    "Faltan entradas obligatorias en el ZIP");
        }

        if (fichajes.length == 0) {
            throw new LoteInvalidoException(
                    "fichajes_bruto.dat vacío (0 bytes)");
        }

        if (fichajes.length % BYTES_REGISTRO != 0) {
            throw new LoteInvalidoException(
                    "fichajes_bruto.dat corrupto (no múltiplo de 14 B)",
                    "fichajes_bruto.dat no múltiplo de 14 bytes");
        }

        Map<Integer, Alumno> alumnos = leerNotas(notas);

        List<Falta> faltas = new ArrayList<>();
        int descartados = leerFichajes(fichajes, faltas);

        return new LoteValidado(alumnos, faltas, descartados);
    }

    // Interpreta las notas del fichero de texto y crea el censo de alumnos
    private static Map<Integer, Alumno> leerNotas(byte[] datos)
            throws IOException, LoteInvalidoException {

        Map<Integer, Alumno> alumnos = new LinkedHashMap<>();

        try (var lector = new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(datos), StandardCharsets.UTF_8))) {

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
                    throw new LoteInvalidoException(
                            "volcado_notas_bruto.txt con formato incorrecto");
                }

                // Solo incorporamos alumnos de 2DAM
                if (!"2DAM".equals(campos[2].trim())) {
                    continue;
                }

                int id = Integer.parseInt(campos[0].trim());
                String nombre = campos[1].trim();
                double[] notasAlumno = new double[4];

                for (int i = 0; i < 4; i++) {

                    String nota = campos[i + 3].trim();

                    // Un guion equivale a una nota de cero
                    notasAlumno[i] = nota.equals("-")
                            ? 0.0
                            : Double.parseDouble(nota.replace(',', '.'));
                }

                // Si el ID ya existe, prevalece la última línea
                alumnos.put(id, new Alumno(id, nombre, notasAlumno));
            }

        } catch (NumberFormatException e) {
            throw new LoteInvalidoException(
                    "volcado_notas_bruto.txt con un dato numérico incorrecto");
        }

        return alumnos;
    }

    // Lee los registros binarios: guarda las faltas de 2DAM y
    // devuelve cuántos registros de otros grupos se han descartado
    private static int leerFichajes(byte[] datos, List<Falta> faltas)
            throws IOException, LoteInvalidoException {

        int descartados = 0;

        try (DataInputStream entrada = new DataInputStream(
                new ByteArrayInputStream(datos))) {

            for (int i = 0; i < datos.length / BYTES_REGISTRO; i++) {

                int id = entrada.readInt();

                // El grupo ocupa exactamente 6 bytes
                byte[] grupoBytes = new byte[6];
                entrada.readFully(grupoBytes);
                String grupo = new String(grupoBytes, StandardCharsets.UTF_8).trim();

                int modulo = entrada.readShort();
                int horas = entrada.readShort();

                if (!"2DAM".equals(grupo)) {
                    descartados++;
                    continue;
                }

                if (modulo < 0 || modulo > 3 || horas < 0) {
                    throw new LoteInvalidoException(
                            "fichajes_bruto.dat con un registro incorrecto");
                }

                // Solo los IDs del histórico (1001-1010)
                if (id >= ID_MIN && id <= ID_MAX) {
                    faltas.add(new Falta(id, modulo, horas));
                }
            }
        }

        return descartados;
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

    }

    // Crea el histórico binario con los 10 alumnos si todavía no existe
    private static void inicializarHistorico() throws IOException {

        Files.createDirectories(RUTA_INFORMES);

        // Si ya existe y tiene el tamaño correcto, conservamos sus datos
        if (Files.exists(RUTA_HISTORICO)
                && Files.size(RUTA_HISTORICO) == 120) {
            return;
        }

        try (RandomAccessFile archivo = new RandomAccessFile(
                RUTA_HISTORICO.toFile(), "rw")) {

            archivo.setLength(0);

            // Cada alumno ocupa 12 bytes: 4 del ID y 8 de las faltas
            for (int id = ID_MIN; id <= ID_MAX; id++) {

                archivo.writeInt(id);

                // Cuatro módulos, cada uno almacenado en un short
                for (int i = 0; i < 4; i++) {
                    archivo.writeShort(0);
                }
            }
        }
    }

    // Suma in-place las horas de falta en el histórico binario
    private static void acumularFaltas(List<Falta> faltas) throws IOException {

        try (RandomAccessFile archivo = new RandomAccessFile(
                RUTA_HISTORICO.toFile(), "rw")) {

            for (Falta falta : faltas) {

                // Posición del registro del alumno
                long posicion = (long) (falta.id() - ID_MIN) * 12;

                archivo.seek(posicion);

                if (archivo.readInt() != falta.id()) {
                    throw new IOException("El ID del histórico no coincide.");
                }

                // Nos situamos en las horas del módulo correspondiente
                long posicionModulo = posicion + 4 + falta.modulo() * 2L;

                archivo.seek(posicionModulo);
                int nuevoTotal = archivo.readShort() + falta.horas();

                if (nuevoTotal > Short.MAX_VALUE) {
                    throw new IOException("Se ha superado el máximo de horas.");
                }

                archivo.seek(posicionModulo);
                archivo.writeShort(nuevoTotal);
            }
        }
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
                                porcentajeFaltas(horasFalta, modulo);

                        String estado = pierdeEvaluacionContinua(porcentaje)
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
    }

    // Mueve un lote ZIP (ya cerrado) a la carpeta indicada
    private static Path moverLote(Path lote, Path destino)
            throws IOException {

        Files.createDirectories(destino);

        Path nuevoDestino = destino.resolve(lote.getFileName());

        try {
            Files.move(lote, nuevoDestino,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            // Si el sistema no admite el movimiento atómico, movemos normal
            Files.move(lote, nuevoDestino,
                    StandardCopyOption.REPLACE_EXISTING);
        }

        return nuevoDestino;
    }

    // Lee del histórico las horas de falta de los 4 módulos de un alumno
    static int[] leerFaltasAlumno(int id) throws IOException {

        int[] faltas = new int[4];

        // Alumnos fuera del histórico: sin faltas registradas
        if (id < ID_MIN || id > ID_MAX || !Files.exists(RUTA_HISTORICO)) {
            return faltas;
        }

        long posicion = (long) (id - ID_MIN) * 12;

        try (RandomAccessFile archivo = new RandomAccessFile(
                RUTA_HISTORICO.toFile(), "r")) {

            archivo.seek(posicion);

            if (archivo.readInt() != id) {
                throw new IOException("El ID del histórico no coincide.");
            }

            for (int modulo = 0; modulo < 4; modulo++) {
                faltas[modulo] = archivo.readShort();
            }
        }

        return faltas;
    }

    // Porcentaje de faltas sobre las horas totales del módulo
    static double porcentajeFaltas(int horasFalta, int modulo) {
        return horasFalta * 100.0 / HORAS_TOTALES[modulo];
    }

    // Pérdida de evaluación continua si se supera el 20 % de faltas
    static boolean pierdeEvaluacionContinua(double porcentaje) {
        return porcentaje > UMBRAL_PERDIDA_EC;
    }

    // Consulta el expediente académico de un alumno mediante su ID
    public static void consultarExpediente(
            int id, Map<Integer, Alumno> alumnos) throws IOException {

        Alumno alumno = alumnos.get(id);

        if (alumno == null) {
            System.out.println("[ERROR] No existe ningún alumno de 2º DAM con el ID " + id + ".");
            return;
        }

        // Comprobamos que existe el histórico de faltas
        if (!Files.exists(RUTA_HISTORICO)) {
            System.out.println("[ERROR] No existe el histórico de faltas.");
            return;
        }

        int[] faltas = leerFaltasAlumno(id);

        System.out.println(SEPARADOR);
        System.out.println("  EXPEDIENTE ACADÉMICO (2º DAM)");
        System.out.println("  ID: " + id + " | Nombre: " + alumno.getNombre());

        for (int modulo = 0; modulo < 4; modulo++) {

            double porcentaje = porcentajeFaltas(faltas[modulo], modulo);

            System.out.printf(
                    ES,
                    "  %-4s: Nota = %.2f | Faltas = %d/%3d h (%5.2f%%) [%s]%n",
                    MODULOS[modulo],
                    alumno.getNotas()[modulo],
                    faltas[modulo],
                    HORAS_TOTALES[modulo],
                    porcentaje,
                    pierdeEvaluacionContinua(porcentaje) ? "PERDIDA_EC" : "NORMAL");
        }

        System.out.println(SEPARADOR);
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
