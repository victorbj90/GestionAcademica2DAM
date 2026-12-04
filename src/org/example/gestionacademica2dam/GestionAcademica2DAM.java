package org.example.gestionacademica2dam;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Scanner;
import java.util.stream.Stream;

public class GestionAcademica2DAM {

    // Ruta del censo consolidado
    private static final Path RUTA_CENSO = Rutas.CENSO;

    private static final String LINEA_DOBLE = "=".repeat(70);
    private static final String LINEA_SIMPLE = "-".repeat(70);

    public static void main(String[] args) {

        // Paso 0.1: estructura de carpetas con NIO.2
        String estadoEstructura = crearEstructura();

        // Paso 0.2: censo en RAM (vacío si todavía no existe el CSV)
        Map<Integer, Alumno> alumnos;

        try {
            alumnos = ProcesadorLotes.cargarCenso();
        } catch (IOException | NumberFormatException e) {
            System.out.println("[ERROR] No se pudo cargar el censo de alumnos.");
            alumnos = new LinkedHashMap<>();
        }
        // Paso 0.3: logs en /logs/ e hilo demonio de vigilancia
        RegistroEtl.iniciar();

        // Paso 0.4: cabecera y menú principal
        mostrarCabecera(estadoEstructura);

        Scanner scanner = new Scanner(System.in);
        int opcion;

        do {
            mostrarMenu();

            System.out.print("Seleccione una opción: ");
            // Si se cierra la entrada estándar, salimos como con la opción 0
            String entrada = scanner.hasNextLine() ? scanner.nextLine() : "0";

            try {
                opcion = Integer.parseInt(entrada);

                switch (opcion) {
                    case 1:
                        GeneradorDatosPrueba.generarLote();
                        break;

                    case 2:
                        ProcesadorLotes.procesarLotes();

                        // Recargamos el censo para que la consulta vea los datos nuevos
                        try {
                            alumnos = ProcesadorLotes.cargarCenso();
                        } catch (IOException e) {
                            System.out.println("[ERROR] No se pudo recargar el censo de alumnos.");
                        }
                        break;

                    case 3:
                        System.out.print("Introduzca el ID del alumno de 2º DAM: ");
                        String textoId = scanner.hasNextLine()
                                ? scanner.nextLine().trim() : "";

                        int idConsulta;

                        try {
                            idConsulta = Integer.parseInt(textoId);
                        } catch (NumberFormatException e) {
                            System.out.println("[ERROR] El ID debe ser un número entero.");
                            break;
                        }

                        try {
                            ProcesadorLotes.consultarExpediente(idConsulta, alumnos);
                        } catch (IOException e) {
                            System.out.println("[ERROR] No se pudo consultar el expediente: "
                                    + e.getMessage());
                        }
                        break;

                    case 4:
                        ActaFinal.emitir(alumnos);
                        break;

                    case 0:
                        RegistroEtl.detener();
                        System.out.println("Cerrando Motor ETL Académico. ¡Hasta pronto!");
                        break;

                    default:
                        System.out.println("[ERROR] Opción no válida.");
                }
            } catch (NumberFormatException e) {
                opcion = -1;
                System.out.println("[ERROR] Introduzca un número válido.");
            }

        } while (opcion != 0);
        scanner.close();
    }

    // Crea la carpeta raíz y sus subdirectorios y devuelve la línea de estado
    private static String crearEstructura() {

        try {
            Files.createDirectories(Rutas.RAIZ);

            for (Path carpeta : Rutas.SUBCARPETAS) {
                Files.createDirectories(carpeta);
            }

            return "[NIO.2] Estructura verificada en: "
                    + Rutas.mostrar(Rutas.RAIZ) + "/";

        } catch (IOException e) {
            return "[ERROR] No se pudo crear la estructura de carpetas: "
                    + e.getMessage();
        }
    }

    // Cabecera que se muestra una sola vez, al arrancar
    private static void mostrarCabecera(String estadoEstructura) {
        System.out.println(LINEA_DOBLE);
        System.out.println("  MOTOR ETL ACADÉMICO 2º DAM - GESTIÓN DE NOTAS Y ASISTENCIA");
        System.out.println(LINEA_DOBLE);
        System.out.println(estadoEstructura);
    }

    // Muestra el estado del sistema y el menú principal
    private static void mostrarMenu() {

        System.out.println("[ESTADO] Lotes .zip pendientes en /pendientes/: "
                + contarLotesPendientes()
                + " | Censo consolidado: "
                + (Files.exists(RUTA_CENSO) ? "SÍ" : "NO"));

        System.out.println(LINEA_SIMPLE);
        System.out.println("  MENÚ PRINCIPAL");
        System.out.println("  1. Generar lote de prueba (GeneradorDatosPrueba)");
        System.out.println("  2. Consumir y procesar lotes de /pendientes/");
        System.out.println("  3. Consultar expediente de alumno (por ID)");
        System.out.println("  4. Emitir Acta Final de Titulación");
        System.out.println("  0. Salir");
        System.out.println(LINEA_SIMPLE);
    }

    // Cuenta los archivos ZIP de la carpeta pendientes
    private static int contarLotesPendientes() {
        Path rutaPendientes = Rutas.PENDIENTES;

        try (Stream<Path> archivos = Files.list(rutaPendientes)) {
            return (int) archivos
                    .filter(Files::isRegularFile)
                    .filter(archivo -> archivo.getFileName().toString().toLowerCase().endsWith(".zip"))
                    .count();

        } catch (IOException e) {
            System.out.println("[ERROR] No se pudieron contar los lotes pendientes.");
            return 0;
        }
    }
}

