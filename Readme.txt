# Póker HORSE (proyectoKotlinCartas)

**Integrantes:**
Jose Mario Castro
Kendal Chacon Chaves
Pablo Valverde Barrantes
Alejandro Jimenez Segura

## Descripción

Aplicación Android de póker hecha en Kotlin con Jetpack Compose. Se juega contra bots
(un jugador humano y varios bots) o en red local.

En el modo HORSE se van alternando cinco variantes: Texas Hold'em, Omaha Hi, Razz,
Seven Card Stud y Seven Card Stud Hi-Lo. También se puede jugar una sola variante.
Las apuestas son de límite fijo.

El proyecto tiene dos módulos de Gradle:

- **`:core`**: las reglas del juego, en Kotlin puro (sin Android).
- **`:app`**: la interfaz y el modo en red local. Solo muestra lo que decide el motor de `:core`.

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


