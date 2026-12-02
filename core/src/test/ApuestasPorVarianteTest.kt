package poker

import poker.modelo.Accion
import poker.modelo.Calle
import poker.modelo.Carta
import poker.modelo.Jugador
import poker.modelo.MazoFijo
import poker.modelo.Palo
import poker.modelo.Rango
import poker.modelo.Variante
import poker.modelo.mazoOrdenado
import poker.motor.EstadoMano
import poker.motor.MotorDeJuego
import poker.motor.ResultadoAccion
import poker.modelo.MazoAleatorio
import kotlin.random.Random
import poker.variantes.ApuestasConCiegas
import poker.variantes.ConfiguracionPartida
import poker.variantes.EstructuraDeApuestas
import poker.variantes.HoldemReglas
import poker.variantes.ManoVisible
import poker.variantes.ReglasVariante
import poker.variantes.reglasPredeterminadas
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ApuestasPorVarianteTest {
    private val motor = MotorDeJuego(reglasPredeterminadas())

    private fun mesa(n: Int = 3) = (0 until n).map { Jugador(it, "P$it", 500) }

    private fun iniciar(variante: Variante, m: MotorDeJuego = motor): EstadoMano =
        m.iniciarNuevaMano(variante, mesa(), 0, MazoFijo(mazoOrdenado()), ciegaGrande = 20)

    @Test
    fun `holdem cobra ciegas y la accion empieza despues de la ciega grande`() {
        val e = iniciar(Variante.HOLDEM)
        assertEquals(10, e.jugadores[1].aporteEnCalle)
        assertEquals(20, e.jugadores[2].aporteEnCalle)
        assertEquals(0, e.bote)
        assertEquals(20, e.apuestaMasAlta)
        assertEquals(0, e.turnoActual)
    }

    @Test
    fun `stud cobra antes y bring-in a la carta visible mas baja`() {
        // Cartas visibles con el mazo ordenado: P0 4♥, P1 7♥, P2 10♥
        val e = iniciar(Variante.SEVEN_CARD_STUD)
        assertEquals(15, e.bote)               // 3 antes de 5
        assertEquals(10, e.jugadores[0].aporteEnCalle) // P0 paga el bring-in
        assertEquals(0, e.jugadores[1].aporteEnCalle)
        assertEquals(10, e.apuestaMasAlta)
        assertEquals(1, e.turnoActual)         // habla el que sigue al bring-in
    }

    @Test
    fun `razz asigna el bring-in a la carta visible mas alta con el mismo motor`() {
        val e = iniciar(Variante.RAZZ)
        assertEquals(15, e.bote)
        assertEquals(10, e.jugadores[2].aporteEnCalle) // P2 tiene el 10♥, la más alta
        assertEquals(0, e.turnoActual)
    }

    @Test
    fun `las apuestas forzadas conservan las fichas en todas las variantes`() {
        Variante.entries.forEach { variante ->
            val e = iniciar(variante)
            assertEquals(1500, e.totalFichasEnMesa, "Fichas no conservadas en $variante")
        }
    }

    @Test
    fun `las apuestas de turn y river en holdem son el doble`() {
        val cfg = ConfiguracionPartida(20)
        val reglas = ApuestasConCiegas()
        assertEquals(20, reglas.estructuraDeApuestas(cfg, Calle.FLOP).apuestaMinima)
        assertEquals(40, reglas.estructuraDeApuestas(cfg, Calle.TURN).apuestaMinima)
    }

    @Test
    fun `una variante nueva se usa en el motor sin modificarlo`() {
        // Hold'em con ciegas dobles: solo implementa el contrato, el motor no cambia.
        class HoldemCiegasDobles(private val base: ReglasVariante) : ReglasVariante by base {
            override fun estructuraDeApuestas(
                configuracion: ConfiguracionPartida,
                calle: Calle
            ): EstructuraDeApuestas =
                base.estructuraDeApuestas(ConfiguracionPartida(configuracion.ciegaGrande * 2), calle)
        }
        val motorNuevo = MotorDeJuego(mapOf(Variante.HOLDEM to HoldemCiegasDobles(HoldemReglas())))
        val e = iniciar(Variante.HOLDEM, motorNuevo)
        assertEquals(20, e.jugadores[1].aporteEnCalle)
        assertEquals(40, e.jugadores[2].aporteEnCalle)
    }

    @Test
    fun `entre manos visibles de stud el par le gana a la carta alta`() {
        val par = listOf(Carta(Rango.CINCO, Palo.PICAS), Carta(Rango.CINCO, Palo.CORAZONES))
        val alta = listOf(Carta(Rango.AS, Palo.PICAS), Carta(Rango.REY, Palo.CORAZONES))
        assertTrue(ManoVisible.comparar(ManoVisible.claveAlta(par), ManoVisible.claveAlta(alta)) > 0)
    }

    @Test
    fun `entre manos visibles de razz gana la mas baja y los pares pierden`() {
        val baja = listOf(Carta(Rango.AS, Palo.PICAS), Carta(Rango.CUATRO, Palo.CORAZONES))
        val alta = listOf(Carta(Rango.SIETE, Palo.PICAS), Carta(Rango.DOS, Palo.CORAZONES))
        val par = listOf(Carta(Rango.DOS, Palo.PICAS), Carta(Rango.DOS, Palo.DIAMANTES))
        assertTrue(ManoVisible.comparar(ManoVisible.claveBaja(baja), ManoVisible.claveBaja(alta)) < 0)
        assertTrue(ManoVisible.comparar(ManoVisible.claveBaja(alta), ManoVisible.claveBaja(par)) < 0)
    }

    @Test
    fun `manos completas aleatorias terminan en todas las variantes y conservan las fichas`() {
        val azar = Random(2026)
        Variante.entries.forEach { variante ->
            repeat(60) { intento ->
                val n = 2 + azar.nextInt(5) // 2 a 6 jugadores
                var e = motor.iniciarNuevaMano(
                    variante, mesa(n), intento % n, MazoAleatorio(azar.nextLong()), ciegaGrande = 20
                )
                val total = e.totalFichasEnMesa
                var pasos = 0
                while (!e.manoTerminada) {
                    val legales = motor.accionesLegales(e).toList()
                    assertTrue(legales.isNotEmpty(), "Sin acciones legales en $variante: ${e.calle}")
                    val resultado = motor.aplicar(e, legales[azar.nextInt(legales.size)])
                    e = (resultado as ResultadoAccion.Aplicada).estado
                    assertEquals(total, e.totalFichasEnMesa, "Fichas no conservadas en $variante")
                    assertTrue(++pasos < 500, "La mano no termina en $variante")
                }
                assertEquals(total, e.jugadores.sumOf { it.pila }, "Reparto final descuadrado en $variante")
            }
        }
    }

    @Test
    fun `con apuestas fijas el motor rechaza montos distintos al de la variante`() {
        val e = iniciar(Variante.HOLDEM)               // turno de P0, hay que igualar 20
        val rechazada = motor.aplicar(e, Accion.Raise(127))
        assertTrue(rechazada is ResultadoAccion.Rechazada)
        val valida = motor.aplicar(e, Accion.Raise(40)) // igualar 20 + subida fija de 20
        assertTrue(valida is ResultadoAccion.Aplicada)
    }

    @Test
    fun `no se ofrece all-in con fichas de sobra y si cuando la pila no alcanza`() {
        val e = iniciar(Variante.HOLDEM)
        assertTrue(motor.accionesLegales(e).none { it is Accion.AllIn })

        val corto = motor.iniciarNuevaMano(
            Variante.HOLDEM,
            listOf(Jugador(0, "P0", 15), Jugador(1, "P1", 500), Jugador(2, "P2", 500)),
            0, MazoFijo(mazoOrdenado()), ciegaGrande = 20
        )
        assertTrue(motor.accionesLegales(corto).any { it is Accion.AllIn })
    }
}
