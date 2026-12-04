package org.example.gestionacademica2dam;

import java.nio.file.Path;

// Rutas centralizadas del sistema de ficheros de la aplicación
public final class Rutas {

    public static final Path RAIZ = Path.of("gestion_academica_2dam");

    public static final Path PENDIENTES = RAIZ.resolve("pendientes");
    public static final Path PROCESADOS = RAIZ.resolve("procesados");
    public static final Path ERRORES = RAIZ.resolve("errores");
    public static final Path INFORMES = RAIZ.resolve("informes");
    public static final Path LOGS = RAIZ.resolve("logs");

    // Subdirectorios que necesita la aplicación
    public static final Path[] SUBCARPETAS = {
            PENDIENTES, PROCESADOS, ERRORES, INFORMES, LOGS
    };

    public static final Path CENSO = INFORMES.resolve("calificaciones_2dam.csv");
    public static final Path HISTORICO = INFORMES.resolve("historico_faltas_2dam.dat");
    public static final Path ABSENTISMO = INFORMES.resolve("informe_absentismo_2dam.csv");
    public static final Path ACTA = INFORMES.resolve("acta_final_2dam.csv");

    private Rutas() {
    }

    // Devuelve la ruta con '/' como separador, también en Windows
    public static String mostrar(Path ruta) {
        return ruta.toString().replace('\\', '/');
    }
}
