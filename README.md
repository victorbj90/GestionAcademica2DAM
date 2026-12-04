# Gestión Académica 2º DAM — Motor ETL de notas y asistencia

Aplicación de consola en Java que simula un pequeño proceso **ETL** (extraer, transformar y cargar) para el grupo de 2º DAM:

1. **Extrae** lotes semanales en `.zip` que contienen un volcado de notas en texto y un fichero binario de fichajes (faltas).
2. **Transforma** los datos: valida el formato, normaliza las notas, filtra solo los alumnos de 2DAM y acumula horas de falta.
3. **Carga** los resultados en ficheros de informe (CSV y un histórico binario de acceso aleatorio).

Proyecto didáctico centrado en el manejo de ficheros en Java: **NIO.2** (`Path`, `Files`), flujos de texto y binarios (`DataInputStream`/`DataOutputStream`), **ZIP** (`ZipInputStream`/`ZipOutputStream`) y **`RandomAccessFile`**.

---

## Requisitos

- **JDK 17** o superior (se usa `Stream.toList()`, disponible desde Java 16). El proyecto IntelliJ está configurado con `openjdk-17`.
- No tiene dependencias externas ni sistema de build (Maven/Gradle): es un proyecto IntelliJ IDEA simple (`GestionAcademica2DAM.iml`).

## Cómo ejecutarlo

> ⚠️ Todas las rutas son **relativas** (`gestion_academica_2dam/...`). Ejecuta siempre el programa desde la **raíz del proyecto**, o se creará una estructura de carpetas nueva en otro sitio.

### Desde IntelliJ IDEA

Abre la carpeta del proyecto y ejecuta la clase `org.example.gestionacademica2dam.GestionAcademica2DAM` (el directorio de trabajo por defecto es la raíz del proyecto).

### Desde la terminal

```powershell
javac -encoding UTF-8 -d out src/org/example/gestionacademica2dam/*.java
```

```powershell
java -cp out org.example.gestionacademica2dam.GestionAcademica2DAM
```

> En la consola de Windows los acentos pueden verse mal. Si ocurre, ejecuta antes `chcp 65001` o usa la consola de IntelliJ.

## Menú principal

```
======================================================================
  MOTOR ETL ACADÉMICO 2º DAM - GESTIÓN DE NOTAS Y ASISTENCIA
======================================================================
[NIO.2] Estructura verificada en: gestion_academica_2dam/
[ESTADO] Lotes .zip pendientes en /pendientes/: 0 | Censo consolidado: NO
----------------------------------------------------------------------
  MENÚ PRINCIPAL
  1. Generar lote de prueba (GeneradorDatosPrueba)
  2. Consumir y procesar lotes de /pendientes/
  3. Consultar expediente de alumno (por ID)
  4. Emitir Acta Final de Titulación
  0. Salir
----------------------------------------------------------------------
Seleccione una opción:
```

La cabecera y la línea `[NIO.2]` salen solo al arrancar; la línea `[ESTADO]` y el menú se repiten después de cada opción.

| Opción | Qué hace |
|---|---|
| **1** | Genera el siguiente lote de prueba `lote_2dam_semanaN.zip` en `pendientes/`. El número de semana se calcula buscando el mayor `N` existente en `pendientes/`, `procesados/` y `errores/`. |
| **2** | Procesa los `.zip` de `pendientes/` por orden de nombre. Cada lote se valida entero en memoria antes de tocar el histórico: si es válido se acumulan sus faltas y va a `procesados/`; si no (vacío, corrupto, sin entradas, datos incorrectos) va a `errores/` sin modificar nada. Al final se regeneran una vez el censo y el informe de absentismo y se muestra `Resumen consumo: X lote(s) procesado(s) \| Y lote(s) movido(s) a /errores/.` |
| **3** | Pide un ID de 2º DAM y muestra el expediente: nota y faltas por módulo (leídas del histórico con acceso aleatorio), porcentaje y estado `NORMAL`/`PERDIDA_EC`. |
| **4** | Emite `informes/acta_final_2dam.csv` con el dictamen de cada alumno: `TIT` si aprueba los 4 módulos (nota ≥ 5) **y** no supera el 20 % de faltas en ninguno; si no, `REP`. La nota media solo se rellena para `TIT`. |
| **0** | Detiene el hilo de vigilancia, cierra los ficheros de log (sin dejar `.lck`) y sale. |

Flujo típico: **1 → 2 → 3 → 4**. El censo se carga al arrancar y se recarga automáticamente después de cada procesamiento (opción 2).

## Estructura del proyecto

```
GestionAcademica2DAM/
├── src/org/example/gestionacademica2dam/
│   ├── GestionAcademica2DAM.java   # main: crea carpetas, carga el censo y muestra el menú
│   ├── GeneradorDatosPrueba.java   # genera lotes ZIP de prueba (semana 1 y semana 2)
│   ├── ProcesadorLotes.java        # lee ZIP, valida, genera informes, consulta expedientes
│   ├── ActaFinal.java              # emite el Acta Final de Titulación (opción 4)
│   ├── RegistroEtl.java            # logs (java.util.logging) e hilo demonio de vigilancia
│   ├── Rutas.java                  # rutas centralizadas de carpetas y ficheros
│   └── Alumno.java                 # modelo: id, nombre y 4 notas
└── gestion_academica_2dam/          # datos de trabajo (se crea al arrancar)
    ├── pendientes/                 # lotes .zip por procesar
    ├── procesados/                 # lotes procesados correctamente
    ├── errores/                    # lotes rechazados
    ├── informes/                   # censo CSV, histórico binario, informe de absentismo
    └── logs/                       # actividad, incidencias y vigilancia
```

Todas las carpetas se crean automáticamente al arrancar el programa.

La carpeta `gestion_academica_2dam/` contiene datos generados al ejecutar, así que está en `.gitignore` y no se sube al repositorio.

## Formatos de los ficheros

### Lote ZIP (`lote_2dam_semanaN.zip`)

Debe contener **obligatoriamente** estas dos entradas; si falta alguna, el lote va a `errores/`:

#### `volcado_notas_bruto.txt` (texto UTF-8)

```
ID|NOMBRE_APELLIDOS|GRUPO|AD|DI|PMDM|PSP
1001|María José Núñez|2DAM|6.0|7,0|5.0|5,0
1002|Iñaki Peña|2DAM|6.0|5.5|-|7.0
1011|Carlos Ruiz|1DAM|8.0|7.5|6.0|9.0
```

Reglas de limpieza:
- Se ignoran líneas vacías, comentarios (`#`) y la cabecera (`ID|...`).
- Cada línea debe tener exactamente **7 campos**; si no, el lote entero se rechaza.
- Solo se cargan alumnos del grupo **`2DAM`** (se descartan 1DAM, 2ASIR, etc.).
- Se aceptan decimales con **punto o coma**. Un **`-`** equivale a nota **0**.
- Si un ID aparece varias veces, **prevalece la última línea**.
- Admite caracteres no latinos (p. ej. `陈雨桐`) gracias a UTF-8.

#### `fichajes_bruto.dat` (binario, big-endian)

Registros de **14 bytes**; el tamaño total debe ser múltiplo de 14 y no puede estar vacío:

| Bytes | Tipo | Campo |
|---|---|---|
| 4 | `int` | ID del alumno |
| 6 | texto UTF-8, relleno con espacios | Grupo (`"2DAM  "`, `"1DAM  "`, `"2ASIR "`) |
| 2 | `short` | Módulo: `0`=AD, `1`=DI, `2`=PMDM, `3`=PSP |
| 2 | `short` | Horas de falta |

Se ignoran los registros de otros grupos y los IDs fuera del rango 1001–1010.

### Salidas en `informes/`

| Fichero | Formato | Contenido |
|---|---|---|
| `calificaciones_2dam.csv` | CSV `;`, UTF-8, decimales con coma | Censo de alumnos de 2DAM ordenado por ID: `ID;Alumno;AD;DI;PMDM;PSP`. Se **sobrescribe** con cada lote. |
| `historico_faltas_2dam.dat` | Binario, 120 bytes | 10 registros fijos de 12 bytes (IDs 1001–1010): `int` ID + 4 `short` con las horas de falta acumuladas por módulo. Se accede con `RandomAccessFile` en la posición `(id - 1001) * 12`. **Acumula** entre lotes. |
| `informe_absentismo_2dam.csv` | CSV `;`, UTF-8 con BOM (para Excel) | Una fila por alumno y módulo con faltas: `ID;Alumno;Modulo;Horas_Totales;Horas_Falta;Porcentaje;Estado`. |
| `acta_final_2dam.csv` | CSV `;`, UTF-8 con BOM (para Excel) | Acta de todos los alumnos ordenada por ID: `ID;Alumno;AD;DI;PMDM;PSP;Dictamen;Nota_Media`. Se regenera cada vez que se usa la opción 4. |

### Logs en `logs/`

Se abren al arrancar, en UTF-8 y en modo anexado (se conservan entre sesiones):

| Fichero | Contenido |
|---|---|
| `actividad_etl.log` | Eventos de la opción 2 de nivel `INFORMACIÓN` y superiores (lote procesado, registros descartados, lote movido a `errores/`). |
| `incidencias_errores.log` | Solo `ADVERTENCIA` y `GRAVE`. |
| `vigilancia_sistema.log` | Lo escribe un hilo demonio (`ScheduledExecutorService`) cada 20 s: lotes pendientes y lotes en cuarentena con su tamaño. |

Formato de los dos primeros (igual que el Anexo I):

```
nov 21, 2026 7:45:10 PM GestionAcademica2DAM procesarLotes
GRAVE: Lote movido a /errores/ (lote_vacio.zip): archivo físicamente vacío (0 bytes)
```

### Reglas de absentismo

Horas totales por módulo:

| Módulo | AD | DI | PMDM | PSP |
|---|---|---|---|---|
| Horas | 120 | 120 | 100 | 80 |

Si las faltas superan el **20 %** de las horas del módulo, el estado es **`PERDIDA_EC`** (pérdida de evaluación continua); si no, **`NORMAL`**.

## Reproducir la simulación del Anexo I

1. Parte de una carpeta limpia: borra `gestion_academica_2dam/` entera (es un dato generado).
2. **Sesión 1:** arranca y ejecuta `1`, `2`, `3` (ID `1001`), `4` y `0`.
3. **Sesión 2:** vuelve a arrancar (el censo sale como `SÍ`) y ejecuta `1`. Antes de la opción `2`, copia a mano en `pendientes/` dos lotes defectuosos:
   - `lote_vacio.zip`: un fichero de 0 bytes.
   - `lote_corrupto.zip`: un ZIP con `volcado_notas_bruto.txt` y un `fichajes_bruto.dat` cuyo tamaño no sea múltiplo de 14.
4. Ejecuta `2` y `0`. Al terminar, `procesados/` tiene las semanas 1 y 2, `errores/` los dos lotes defectuosos, y los ficheros de `informes/` y `logs/` coinciden con los del Anexo I.

Si no borras la carpeta, el generador seguirá numerando (semana 3, 4…) y el histórico seguirá acumulando faltas.

## Limitaciones conocidas

- El **histórico binario está limitado a los IDs 1001–1010**; cualquier otro ID se ignora en los fichajes.
- El **generador solo tiene dos juegos de fichajes**: la semana 1 usa los de la semana 1 y cualquier semana posterior reutiliza los de la semana 2.
- Procesar el **mismo lote dos veces** suma de nuevo sus faltas en el histórico.

## Autor

Proyecto académico del módulo de Acceso a Datos — 2º DAM.
