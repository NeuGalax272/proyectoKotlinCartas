# Póker HORSE (proyectoKotlinCartas)

Aplicación Android de póker con las variantes de HORSE, hecha en Kotlin.
Se juega contra bots (un jugador humano y varios bots) o en red local.

**Integrantes:** 
Jose Mario Castro
Kendal Chacon Chaves
Pablo Valverde Barrantes 
Alejandro Jimenez Segura
## Variantes incluidas

| Variante | Descripción |
|---|---|
| Texas Hold'em | 2 cartas propias y 5 comunitarias; gana la mejor mano alta de 5 |
| Omaha Hi | 4 cartas propias y 5 comunitarias; se usan exactamente 2 propias y 3 comunitarias |
| Razz | Stud de 7 cartas; gana la mejor mano baja (A-5) |
| Seven Card Stud | Stud de 7 cartas; gana la mejor mano alta |
| Seven Card Stud Hi-Lo | Stud de 7 cartas; el bote se divide entre mejor alta y mejor baja (8 o mejor) |

Las apuestas son de **límite fijo**: la apuesta y la subida tienen un monto fijo por calle
(se duplica en turn y river en Hold'em/Omaha, y desde la quinta calle en Stud).
Hold'em y Omaha usan ciegas; Stud, Razz y Hi-Lo usan antes y *bring-in*.
El máximo en Stud es de 7 jugadores (7 cartas por jugador con un mazo de 52).

## Estructura del proyecto

El proyecto tiene dos módulos de Gradle:

- **`:core`**: toda la lógica del juego, en Kotlin puro (sin Android).
  - `modelo/`: cartas, jugadores, acciones, mazo y enumeraciones.
  - `variantes/`: las reglas de cada variante. Cada una implementa `ReglasVariante`,
    que compone el reparto (`PlanDeReparto`) y las apuestas y el orden de acción
    (`ModalidadDeApuestas`).
  - `evaluacion/`: evaluadores de manos (alta, baja Razz, baja 8 o mejor).
  - `motor/`: `MotorDeJuego` (valida y aplica acciones), `EstadoMano` (estado inmutable)
    y `CalculadorDeBotes` (bote principal y botes secundarios).
  - `bots/`: estrategia de los bots y valoración de mano por variante.
- **`:app`**: interfaz en Jetpack Compose y modo multijugador en red local.
  La pantalla solo consulta al motor (`accionesLegales`) y muestra el resultado; no decide reglas.

Idea principal: el motor no sabe qué variante se está jugando. Pregunta a la variante cómo se
reparte, cuánto se apuesta, quién habla primero y quién gana. Para agregar una variante basta
con implementar `ReglasVariante`, sin modificar `MotorDeJuego`.

## Cómo compilar y ejecutar

Requisitos:
- Android Studio reciente (se usó la versión con Android Gradle Plugin 8.7.2)
- JDK 17 o superior (el que trae Android Studio sirve)
- Gradle 8.9 (lo descarga solo el wrapper del proyecto)

Pasos:
1. Descomprimir el proyecto y abrir la carpeta `proyectoKotlinCartas-main` con
   **File → Open** en Android Studio.
2. Esperar a que termine la sincronización de Gradle.
3. Elegir un emulador o un teléfono Android (API 24 o superior) y pulsar **Run ▶**.

## Cómo ejecutar las pruebas

Las pruebas están en `core/src/test/kotlin/poker/` y no necesitan emulador.

- Desde Android Studio: clic derecho sobre la carpeta `core/src/test` → **Run Tests**.
- Desde la terminal, en la raíz del proyecto:

  ```
  gradlew.bat :core:test        (Windows)
  ./gradlew :core:test          (Mac / Linux)
  ```

El reporte queda en `core/build/reports/tests/test/index.html`.

Qué se prueba:
- **Invariantes del dominio:** jugador con pila negativa o nombre vacío, cartas repetidas, conservación de fichas.
- **Comportamiento de cada variante:** evaluación (Omaha 2+3, Razz, Hi-Lo 8 o mejor), ciegas, antes y *bring-in*.
- **Rondas de apuestas:** la ciega grande tiene opción, nadie se salta su turno, una subida reabre la acción.
- **Acciones ilegales:** el motor las rechaza y el estado no cambia.
- **Botes:** un aporte de quien se retiró no genera bote secundario.
- **Manos completas aleatorias** en las cinco variantes, verificando que terminan y no se pierden fichas.
- **Extensibilidad:** una variante nueva funciona en el motor sin modificarlo.

## Registro de pruebas ejecutadas

_(Pegar aquí la captura de Android Studio con las pruebas en verde, o el resumen del reporte:
fecha, número de pruebas y resultado.)_
