
package org.example.gestionacademica2dam;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Scanner;
import java.util.stream.Stream;

public class GestionAcademica2DAM {

    // Ruta del censo consolidado
    private static final Path RUTA_CENSO = Rutas.CENSO;

    public static void main(String[] args) {
        crearEstructura();

        Map<Integer, Alumno> alumnos;

        try {
            alumnos = ProcesadorLotes.cargarCenso();
        } catch (IOException e) {
            System.out.println("[ERROR] No se pudo cargar el censo de alumnos.");
            alumnos = new java.util.LinkedHashMap<>();
        }
        // Logs en /logs/ e hilo demonio de vigilancia
        RegistroEtl.iniciar();

        Scanner scanner = new Scanner(System.in);
        int opcion;

        do {
            mostrarMenu();

            System.out.print("  Seleccione una opción: ");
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

    // Crea la carpeta raíz y sus subdirectorios
    private static void crearEstructura() {

        try {
            Files.createDirectories(Rutas.RAIZ);

            for (Path carpeta : Rutas.SUBCARPETAS) {
                Files.createDirectories(carpeta);
            }

            System.out.println("[NIO.2] Estructura verificada en: "
                    + Rutas.mostrar(Rutas.RAIZ) + "/");
        } catch (IOException e) {
            System.out.println("[ERROR] No se pudo crear la estructura de carpetas.");
            e.printStackTrace();
        }
    }

    // Muestra el menú principal y el estado del sistema
    private static void mostrarMenu() {

        int lotesPendientes = contarLotesPendientes();

        boolean censoExiste = Files.exists(RUTA_CENSO);

        System.out.println("\n======================================================================\n" +
                             "  MOTOR ETL ACADÉMICO 2º DAM - GESTIÓN DE NOTAS Y ASISTENCIA           \n" +
                             "======================================================================\n" +
                             "[ESTADO] Lotes .zip pendientes en /pendientes/: \n" +
                             "  " + lotesPendientes + " | Censo consolidado: \n" +
                             "  " + (censoExiste ? "SÍ" : "NO"));
        System.out.println("----------------------------------------------------------------------\n" +
                           "  MENÚ PRINCIPAL\n" +
                           "  1. Generar lote de prueba (GeneradorDatosPrueba)\n" +
                           "  2. Consumir y procesar lotes de /pendientes/\n" +
                           "  3. Consultar expediente de alumno (por ID)\n" +
                           "  4. Emitir Acta Final de Titulación\n" +
                           "  0. Salir\n" +
                           "----------------------------------------------------------------------");
    }

    // Cuenta los archivos ZIP de la carpeta pendientes
    private static int contarLotesPendientes() {
        Path rutaPendientes = Rutas.PENDIENTES;

        try (Stream<Path> archivos = Files.list(rutaPendientes)) {
            return (int) archivos
                    .filter(Files::isRegularFile)
                    .filter(archivo -> archivo.toString().toLowerCase().endsWith(".zip"))
                    .count();

        } catch (IOException e) {
            System.out.println("[ERROR] No se pudieron contar los lotes pendientes.");
            return 0;
        }
    }
}

