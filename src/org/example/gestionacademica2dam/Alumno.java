
package org.example.gestionacademica2dam;

public class Alumno {

    private int id;
    private String nombre;
    private double[] notas;

    public Alumno(int id, String nombre, double[] notas) {
        this.id = id;
        this.nombre = nombre;
        this.notas = notas;
    }

    public int getId() {
        return id;
    }

    public String getNombre() {
        return nombre;
    }

    public double[] getNotas() {
        return notas;
    }

    public void setNotas(double[] notas) {
        this.notas = notas;
    }
}

