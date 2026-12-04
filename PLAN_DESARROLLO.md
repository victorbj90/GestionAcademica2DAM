# Plan de desarrollo — Práctica RA1 (Motor ETL Académico 2º DAM)

Referencia: *Anexos Técnicos y Guía de Simulación – Práctica RA1 (2.º DAM)*.
El objetivo es que la aplicación reproduzca la **simulación de dos sesiones del Anexo I** y cumpla las **8 buenas prácticas del Anexo III**.

**Criterio de terminado:** se ejecutan las sesiones 1 y 2 del Anexo I en una carpeta limpia y los ficheros resultantes coinciden con los del PDF:
- `calificaciones_2dam.csv`;
- el hex de `historico_faltas_2dam.dat` tras cada sesión;
- los dos `informe_absentismo_2dam.csv`;
- `acta_final_2dam.csv`;
- el contenido de `procesados/`, `errores/` y `logs/`.

Además, la salida de consola debe ser la misma que la del PDF.

---

> **✅ Completado (4 de diciembre de 2026).** Se han simulado las sesiones 1 y 2 en una carpeta limpia y las 29 comprobaciones coinciden con el PDF: consola, censo, hex del histórico en ambas sesiones, informes de absentismo, acta final, carpetas, los tres logs y ausencia de `.lck`. La tabla siguiente es el análisis inicial, antes del desarrollo.

## Estado inicial frente a lo que pide la práctica

| Requisito (PDF) | Estado | Comentario |
|---|---|---|
| Carpeta raíz `gestion_academica_2dam/` y sus 5 subcarpetas | ⚠️ | El código usa `gestion_academia_2dam` (le falta la **c**), en las 3 clases. |
| `Map<Integer, Alumno>` cargado en `main()` desde el CSV | ✅ | Se recarga tras la opción 2. |
| Menú y línea `[ESTADO]` | ⚠️ | `[NIO.2]` sale antes de la cabecera y `[ESTADO]` está partido en varias líneas. |
| Opción 1: generador con semana correlativa N+1 (AIII-1) | ✅ | Busca en `pendientes/`, `procesados/` y `errores/`. |
| Opción 1: contenido del TXT | ⚠️ | Falta la línea de comentario `# EXPORTACION AULA VIRTUAL…`: ocupa 580 bytes y deberían ser 648. |
| Opción 1: grupo de 6 bytes en el binario (AIII-2) | ❌ | Siempre escribe `"2DAM  "`. Los registros de 1011 (`1DAM`) y 1012 (`2ASIR`) deben llevar su grupo real. |
| Opción 1: orden de los registros de la semana 2 | ⚠️ | 1012 debe ser el registro #12 (el último); ahora es el #7. |
| Opción 2: leer el ZIP con `ByteArrayOutputStream` por entrada (AIII-3) | ✅ | El búfer es de 1024 y el PDF recomienda `byte[4096]`. |
| Opción 2: orden de procesamiento | ❌ | `Files.list` no garantiza ningún orden. Hay que ordenar por nombre. |
| Opción 2: lote vacío (0 bytes) | ⚠️ | Acaba en `errores/`, pero con un mensaje genérico. El PDF pide `[ERROR] Lote vacío (0 bytes), movido a /errores/: …`. |
| Opción 2: lote corrupto (no múltiplo de 14) | ⚠️ | Acaba en `errores/` con otro texto. El PDF pide `[ERROR] fichajes_bruto.dat corrupto (no múltiplo de 14 B), movido a /errores/: …`. |
| Opción 2: lote atómico | ⚠️ | Si un registro falla a mitad, el histórico queda medio actualizado. Hay que validar todo en memoria antes de escribir. |
| Opción 2: mensajes y resumen final | ❌ | Faltan `(Registros de otros grupos descartados: N)`, los mensajes de censo, histórico e informe **una sola vez al final** y `Resumen consumo: X lote(s) procesado(s) \| Y lote(s) movido(s) a /errores/.` |
| Opción 2: `Files.move` con `ATOMIC_MOVE` + `REPLACE_EXISTING` y el ZIP ya cerrado (AIII-4) | ⚠️ | Solo usa `REPLACE_EXISTING`, y mueve el ZIP **antes** de cerrar el flujo (dentro del try-with-resources). |
| `Files.list` en try-with-resources y `split("\\|", -1)` (AIII-5) | ✅ | |
| Histórico de 120 B, ordenado y con salto `pos + 4 + modulo*2L` (AIII-6) | ✅ | |
| Decimales: coma/punto en la lectura y locale `es-ES` en la escritura (AIII-7) | ✅ | |
| BOM: sí en el informe de absentismo y en el acta, no en el censo (AIII-8) | ✅ / ❌ | El acta todavía no existe. |
| Opción 3: formato del expediente | ⚠️ | Cambiar el texto de la pregunta (`Introduzca el ID del alumno de 2º DAM:`), la separación de 70 guiones y el ancho de las columnas (`PSP : …  0/ 80 h ( 0,00%)`). |
| Opción 4: `acta_final_2dam.csv` | ❌ | Sin implementar. |
| Logs con `java.util.logging` (`actividad_etl.log` y `incidencias_errores.log`) | ❌ | Sin implementar. |
| Hilo demonio `ScheduledExecutorService` → `vigilancia_sistema.log` | ❌ | Sin implementar. |
| Opción 0: detener el hilo, cerrar los handlers y no dejar `.lck` | ❌ | Sin implementar. |
| Rutas mostradas con `/` | ⚠️ | En Windows salen con `\`. |

---

## Fases

Están ordenadas por dependencias. Cada fase termina con una comprobación sacada del PDF.

### Fase 1 — Nombre de la carpeta raíz ✅
- Centralizar las rutas en una sola clase (p. ej. `Rutas`) con `gestion_academica_2dam` y sus subcarpetas, para no repetirlas en las tres clases.
- Mostrar las rutas siempre con `/` (función auxiliar de formato).
- ✔ Al arrancar sobre una carpeta limpia se crean las 5 subcarpetas y se imprime `[NIO.2] Estructura verificada en: gestion_academica_2dam/`.

### Fase 2 — Generador de datos (Anexo II) ✅
- Añadir la línea `# EXPORTACION AULA VIRTUAL - CENSO 2DAM (10 ALUMNOS) + OTROS GRUPOS` al principio del TXT.
- Guardar el **grupo** de cada fichaje (`{id, grupo, modulo, horas}`) y escribir `String.format("%-6s", grupo)` → 6 bytes.
- Reordenar la semana 2 según la tabla 2.2 (#02 = 1011 `1DAM` PMDM 5 h; #12 = 1012 `2ASIR` DI 7 h).
- ✔ `volcado_notas_bruto.txt` ocupa 648 bytes, `fichajes_bruto.dat` ocupa 168 bytes y el volcado hex coincide registro a registro con el Anexo II (semanas 1 y 2).

### Fase 3 — Opción 2 reestructurada ✅
1. Listar los `.zip` de `pendientes/` **ordenados por nombre**.
2. Para cada lote:
   - Si `Files.size == 0` → `[ERROR] Lote vacío (0 bytes)…` y se mueve a `errores/`.
   - Leer las entradas con un búfer de 4096 bytes y cerrar el ZIP.
   - Validar las dos entradas. Si el binario no es múltiplo de 14 → `[ERROR] fichajes_bruto.dat corrupto…` y se mueve a `errores/`.
   - Parsear **en memoria** las notas y los fichajes (los registros de otros grupos se descartan y se cuentan).
   - Si todo es válido: actualizar el mapa de alumnos, acumular las faltas en el histórico (in-place), imprimir `[OK] Lote procesado: … (Registros de otros grupos descartados: N)` y moverlo a `procesados/` con `ATOMIC_MOVE` + `REPLACE_EXISTING`.
3. Al terminar el bucle, si al menos un lote fue válido: escribir el censo, actualizar el informe de absentismo e imprimir los 3 mensajes `[OK]`.
4. Imprimir `Resumen consumo: …`.
- ✔ Sesión 1: censo, hex del histórico y absentismo idénticos a la pág. 4–5. Sesión 2 con `lote_corrupto.zip` y `lote_vacio.zip`: salida idéntica a la pág. 8, hex acumulado y absentismo idénticos a la pág. 8–9.

### Fase 4 — Opción 3 (expediente) ✅
- Pregunta: `Introduzca el ID del alumno de 2º DAM: `. Controlar un ID no numérico o que no esté en el censo.
- Formato: `"  %-4s: Nota = %.2f | Faltas = %d/%3d h (%5.2f%%) [%s]"` con locale `es-ES`, y separadores de 70 guiones.
- ✔ La salida para el ID 1001 es igual a la de la pág. 5.

### Fase 5 — Opción 4 (Acta Final de Titulación) ✅
- Generar `informes/acta_final_2dam.csv` en UTF-8 **con BOM**, con la cabecera `ID;Alumno;AD;DI;PMDM;PSP;Dictamen;Nota_Media`.
- `TIT` solo si las 4 notas son ≥ 5 **y** ningún módulo pasa del 20 % de faltas; si no, `REP`. `Nota_Media` (media de 4, 2 decimales con coma) solo se rellena en los `TIT`.
- Si no hay censo o histórico, mostrar un aviso y no generar nada.
- ✔ Después de la semana 1, el acta coincide con la pág. 6 (1003 = REP por faltas). Después de la semana 2 cambia, porque 1005 pasa a REP.

### Fase 6 — Logs, hilo demonio y cierre ✅
- Nueva clase (p. ej. `RegistroEtl`):
  - Un `Logger` con `setUseParentHandlers(false)` para no ensuciar la consola.
  - `FileHandler` → `logs/actividad_etl.log`, en modo *append*, UTF-8, `SimpleFormatter`, nivel `INFO`.
  - `FileHandler` → `logs/incidencias_errores.log`, en modo *append*, UTF-8, `SimpleFormatter`, nivel `WARNING`.
- Registrar en la opción 2:
  - `INFO`: lote procesado.
  - `WARNING`: registros descartados.
  - `SEVERE`: lote movido a `errores/`, con el motivo.
- Hilo de vigilancia:
  - `ScheduledExecutorService` con una `ThreadFactory` que llama a `setDaemon(true)`.
  - Cada X segundos añade a `logs/vigilancia_sistema.log`: `[yyyy-MM-ddTHH:mm:ss] [VIGILANCIA] Pendientes en /pendientes/: N | Cuarentena en /errores/: M -> [nombre (tamaño B), …]`.
- Opción 0: `shutdownNow()`, cerrar los handlers e imprimir `[LOG] Hilo demonio detenido y manejadores de log cerrados.`
- ✔ Tras el Paso 0 existen los 3 logs. Tras la sesión 2 el contenido es como el de la pág. 9. Al salir no queda ningún `.lck` en `logs/`.

### Fase 7 — Fidelidad de consola ✅
- Cabecera → `[NIO.2] …` (solo al arrancar) → `[ESTADO] Lotes .zip pendientes en /pendientes/: N | Censo consolidado: SÍ/NO` en **una línea** → menú.
- Revisar cada mensaje `[OK]`/`[ERROR]` comparándolo con el Anexo I.

### Fase 8 — Prueba completa y documentación ✅
- Simular las 2 sesiones en una carpeta temporal. Crear a mano `lote_corrupto.zip` (binario de 142 B, que no es múltiplo de 14) y `lote_vacio.zip` (0 B) para la sesión 2.
- Comparar los ficheros con el PDF (hexdump del histórico incluido).
- Actualizar `README.md`: nombre de la carpeta, logs, hilo demonio, opción 4 y limitaciones resueltas.

---

## Decisiones pendientes

1. ~~**Datos de ejemplo versionados.**~~ ✅ Resuelto: la carpeta antigua se ha quitado del repositorio y `gestion_academica_2dam/` está en `.gitignore`.
2. **Enunciado principal.** Este PDF son solo los anexos. Si hay un enunciado o una rúbrica aparte (estructura de clases obligatoria, periodo del hilo de vigilancia, entregables…), conviene revisarlo antes de la fase 6.
3. ~~**Origen en las líneas de log.**~~ ✅ Resuelto: igual que el PDF (`logp` con `GestionAcademica2DAM procesarLotes`, niveles en español y `AM/PM`).
4. ~~**Periodo del hilo demonio.**~~ ✅ Resuelto: 20 s.
