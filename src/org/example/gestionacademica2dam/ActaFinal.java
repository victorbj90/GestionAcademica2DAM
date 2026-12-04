package org.example.gestionacademica2dam;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.TreeMap;

// Emisión del Acta Final de Titulación (opción 4)
public final class ActaFinal {

    // Nota mínima para aprobar un módulo
    private static final double NOTA_APROBADO = 5.0;

    private ActaFinal() {
    }

    // Genera informes/acta_final_2dam.csv a partir del censo y del histórico
    public static void emitir(Map<Integer, Alumno> alumnos) {

        if (alumnos.isEmpty()) {
            System.out.println("[ERROR] No hay censo consolidado. "
                    + "Procese antes algún lote (opción 2).");
            return;
        }

        if (!Files.exists(Rutas.HISTORICO)) {
            System.out.println("[ERROR] No existe el histórico de faltas. "
                    + "Procese antes algún lote (opción 2).");
            return;
        }

        try {
            Files.createDirectories(Rutas.INFORMES);

            try (BufferedWriter escritor = Files.newBufferedWriter(
                    Rutas.ACTA, StandardCharsets.UTF_8)) {

                // BOM para que Excel reconozca el UTF-8
                escritor.write('﻿');
                escritor.write("ID;Alumno;AD;DI;PMDM;PSP;Dictamen;Nota_Media");
                escritor.newLine();

                // Recorremos los alumnos ordenados por ID
                for (Alumno alumno : new TreeMap<>(alumnos).values()) {
                    escritor.write(lineaActa(alumno));
                    escritor.newLine();
                }
            }

            System.out.println("[OK] Acta final emitida en: "
                    + Rutas.mostrar(Rutas.ACTA));

        } catch (IOException e) {
            System.out.println("[ERROR] No se pudo emitir el acta final: "
                    + e.getMessage());
        }
    }

    // Construye la línea del acta de un alumno con su dictamen
    private static String lineaActa(Alumno alumno) throws IOException {

        double[] notas = alumno.getNotas();
        int[] faltas = ProcesadorLotes.leerFaltasAlumno(alumno.getId());

        StringBuilder linea = new StringBuilder();
        linea.append(alumno.getId()).append(';').append(alumno.getNombre());

        boolean titula = true;
        double suma = 0;

        for (int modulo = 0; modulo < 4; modulo++) {

            linea.append(';').append(
                    String.format(ProcesadorLotes.ES, "%.2f", notas[modulo]));

            double porcentaje =
                    ProcesadorLotes.porcentajeFaltas(faltas[modulo], modulo);

            // Hay que aprobar todo y no superar el 20 % de faltas en nada
            if (notas[modulo] < NOTA_APROBADO
                    || ProcesadorLotes.pierdeEvaluacionContinua(porcentaje)) {
                titula = false;
            }

            suma += notas[modulo];
        }

        if (titula) {
            linea.append(";TIT;").append(
                    String.format(ProcesadorLotes.ES, "%.2f", suma / 4));
        } else {
            // Los repetidores no tienen nota media
            linea.append(";REP;");
        }

        return linea.toString();
    }
}
