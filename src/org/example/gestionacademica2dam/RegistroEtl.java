package org.example.gestionacademica2dam;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;

// Registro de actividad (java.util.logging) e hilo demonio de vigilancia
public final class RegistroEtl {

    public static final Path LOG_ACTIVIDAD = Rutas.LOGS.resolve("actividad_etl.log");
    public static final Path LOG_INCIDENCIAS = Rutas.LOGS.resolve("incidencias_errores.log");
    public static final Path LOG_VIGILANCIA = Rutas.LOGS.resolve("vigilancia_sistema.log");

    // Origen que aparece en cada línea de log (igual que en el Anexo I)
    private static final String CLASE_ORIGEN = "GestionAcademica2DAM";

    // Cada cuántos segundos escribe el hilo de vigilancia
    private static final long PERIODO_VIGILANCIA_SEGUNDOS = 20;

    private static final DateTimeFormatter FORMATO_VIGILANCIA =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    // Referencia fuerte para que el logger no se libere
    private static final Logger LOGGER = Logger.getLogger("org.example.gestionacademica2dam.etl");

    private static FileHandler manejadorActividad;
    private static FileHandler manejadorIncidencias;
    private static ScheduledExecutorService vigilancia;

    private RegistroEtl() {
    }

    // Abre los dos ficheros de log y arranca el hilo de vigilancia
    public static void iniciar() {
        try {
            Files.createDirectories(Rutas.LOGS);

            LOGGER.setUseParentHandlers(false);
            LOGGER.setLevel(Level.ALL);

            // INFO y superiores
            manejadorActividad = crearManejador(LOG_ACTIVIDAD, Level.INFO);
            // Solo WARNING y SEVERE
            manejadorIncidencias = crearManejador(LOG_INCIDENCIAS, Level.WARNING);

            LOGGER.addHandler(manejadorActividad);
            LOGGER.addHandler(manejadorIncidencias);

            // Creamos el log de vigilancia para que exista desde el arranque
            if (!Files.exists(LOG_VIGILANCIA)) {
                Files.createFile(LOG_VIGILANCIA);
            }

        } catch (IOException e) {
            System.out.println("[ERROR] No se pudieron abrir los ficheros de log: "
                    + e.getMessage());
        }

        iniciarVigilancia();
    }

    // FileHandler en modo anexado, UTF-8 y con el formato del Anexo I
    private static FileHandler crearManejador(Path ruta, Level nivel)
            throws IOException {

        FileHandler manejador = new FileHandler(ruta.toString(), true);
        manejador.setEncoding(StandardCharsets.UTF_8.name());
        manejador.setFormatter(new FormatoLog());
        manejador.setLevel(nivel);
        return manejador;
    }

    // Hilo demonio que anota periódicamente el estado de las carpetas
    private static void iniciarVigilancia() {

        vigilancia = Executors.newSingleThreadScheduledExecutor(tarea -> {
            Thread hilo = new Thread(tarea, "vigilancia-etl");
            // Demonio: no impide que la JVM termine
            hilo.setDaemon(true);
            return hilo;
        });

        vigilancia.scheduleAtFixedRate(RegistroEtl::anotarVigilancia,
                0, PERIODO_VIGILANCIA_SEGUNDOS, TimeUnit.SECONDS);
    }

    // Escribe una línea con los lotes pendientes y los que están en cuarentena
    private static void anotarVigilancia() {
        try {
            long pendientes;

            try (Stream<Path> archivos = Files.list(Rutas.PENDIENTES)) {
                pendientes = archivos
                        .filter(Files::isRegularFile)
                        .filter(a -> a.getFileName().toString()
                                .toLowerCase().endsWith(".zip"))
                        .count();
            }

            List<Path> cuarentena;

            try (Stream<Path> archivos = Files.list(Rutas.ERRORES)) {
                cuarentena = archivos
                        .filter(Files::isRegularFile)
                        .sorted()
                        .toList();
            }

            StringBuilder linea = new StringBuilder()
                    .append('[').append(LocalDateTime.now().format(FORMATO_VIGILANCIA))
                    .append("] [VIGILANCIA] Pendientes en /pendientes/: ").append(pendientes)
                    .append(" | Cuarentena en /errores/: ").append(cuarentena.size());

            if (!cuarentena.isEmpty()) {
                linea.append(" -> [");

                for (int i = 0; i < cuarentena.size(); i++) {
                    Path lote = cuarentena.get(i);

                    if (i > 0) {
                        linea.append(", ");
                    }

                    linea.append(lote.getFileName())
                            .append(" (").append(Files.size(lote)).append(" B)");
                }

                linea.append(']');
            }

            linea.append(System.lineSeparator());

            Files.writeString(LOG_VIGILANCIA, linea, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        } catch (IOException | RuntimeException e) {
            // Un fallo puntual (p. ej. un lote moviéndose) no debe parar el hilo
        }
    }

    // Registra un evento de la Opción 2 con el origen del Anexo I
    public static void lotes(Level nivel, String mensaje) {
        LOGGER.logp(nivel, CLASE_ORIGEN, "procesarLotes", mensaje);
    }

    // Detiene el hilo demonio y cierra los manejadores (borra los .lck)
    public static void detener() {
        if (vigilancia != null) {
            vigilancia.shutdownNow();

            try {
                vigilancia.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        for (Handler manejador : new Handler[]{manejadorActividad, manejadorIncidencias}) {
            if (manejador != null) {
                LOGGER.removeHandler(manejador);
                manejador.close();
            }
        }

        System.out.println("[LOG] Hilo demonio detenido y manejadores de log cerrados.");
    }

    // Formato del Anexo I: "nov 21, 2026 7:45:10 PM Clase metodo"
    // seguido de "INFORMACIÓN: mensaje"
    private static final class FormatoLog extends Formatter {

        private static final DateTimeFormatter MES =
                DateTimeFormatter.ofPattern("MMM", Locale.forLanguageTag("es-ES"));

        private static final DateTimeFormatter RESTO =
                DateTimeFormatter.ofPattern("dd, yyyy h:mm:ss a", Locale.US);

        @Override
        public String format(LogRecord registro) {

            LocalDateTime fecha = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(registro.getMillis()), ZoneId.systemDefault());

            String mes = fecha.format(MES).replace(".", "");

            return mes + " " + fecha.format(RESTO) + " "
                    + registro.getSourceClassName() + " "
                    + registro.getSourceMethodName() + System.lineSeparator()
                    + nombreNivel(registro.getLevel()) + ": "
                    + formatMessage(registro) + System.lineSeparator();
        }

        // Nombres de nivel en español, como en el Anexo I
        private static String nombreNivel(Level nivel) {
            if (nivel == Level.SEVERE) {
                return "GRAVE";
            }
            if (nivel == Level.WARNING) {
                return "ADVERTENCIA";
            }
            if (nivel == Level.INFO) {
                return "INFORMACIÓN";
            }
            return nivel.getName();
        }
    }
}
