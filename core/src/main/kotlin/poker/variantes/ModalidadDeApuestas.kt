package poker.variantes

import poker.modelo.Calle
import poker.modelo.Carta
import poker.modelo.Jugador
import poker.modelo.Palo
import poker.modelo.Rango
import poker.motor.EstadoMano

/** Parámetros de la mesa que no dependen de la variante. */
data class ConfiguracionPartida(val ciegaGrande: Int = 20) {
    init {
        require(ciegaGrande > 0) { "La ciega grande debe ser positiva" }
    }
}

/** Montos que una variante exige en una calle (apuestas de tamaño fijo). */
data class EstructuraDeApuestas(
    val apuestaMinima: Int,
    val ante: Int = 0,
    val ciegaChica: Int = 0,
    val ciegaGrande: Int = 0,
    val bringIn: Int = 0
) {
    init {
        require(apuestaMinima > 0) { "La apuesta mínima debe ser positiva" }
        require(ante >= 0 && ciegaChica >= 0 && ciegaGrande >= 0 && bringIn >= 0) {
            "Los montos obligatorios no pueden ser negativos"
        }
    }
}

enum class TipoAporte(val descripcion: String) {
    ANTE("ante"),
    CIEGA_CHICA("ciega chica"),
    CIEGA_GRANDE("ciega grande"),
    BRING_IN("bring-in")
}

/** Aporte obligatorio que el motor descuenta de la pila del jugador al iniciar la mano. */
data class AporteForzado(val asiento: Int, val monto: Int, val tipo: TipoAporte) {
    init {
        require(monto > 0) { "El aporte forzado debe ser positivo" }
    }
}

/**
 * Contrato de las apuestas de una variante: cuánto se apuesta, qué se paga de forma
 * obligatoria y quién habla primero. El motor lo consulta sin saber qué variante es.
 */
interface ModalidadDeApuestas {

    fun estructuraDeApuestas(configuracion: ConfiguracionPartida, calle: Calle): EstructuraDeApuestas

    /** Aportes obligatorios de la primera calle. Se llama cuando las cartas iniciales ya están repartidas. */
    fun apuestasForzadas(
        jugadores: List<Jugador>,
        dealerIndex: Int,
        estructura: EstructuraDeApuestas
    ): List<AporteForzado>

    /** Asientos en el orden en que se recorre la mesa al empezar la calle: el primero habla primero. */
    fun determinarOrdenDeAccion(estado: EstadoMano): List<Int>
}

/** Hold'em y Omaha: ciega chica y grande; apuestas pequeñas en pre-flop y flop, dobles en turn y river. */
class ApuestasConCiegas : ModalidadDeApuestas {

    override fun estructuraDeApuestas(
        configuracion: ConfiguracionPartida,
        calle: Calle
    ): EstructuraDeApuestas {
        val grande = configuracion.ciegaGrande
        val apuesta = if (calle == Calle.TURN || calle == Calle.RIVER) grande * 2 else grande
        return EstructuraDeApuestas(
            apuestaMinima = apuesta,
            ciegaChica = maxOf(1, grande / 2),
            ciegaGrande = grande
        )
    }

    override fun apuestasForzadas(
        jugadores: List<Jugador>,
        dealerIndex: Int,
        estructura: EstructuraDeApuestas
    ): List<AporteForzado> {
        val n = jugadores.size
        return listOf(
            AporteForzado(jugadores[(dealerIndex + 1) % n].asiento, estructura.ciegaChica, TipoAporte.CIEGA_CHICA),
            AporteForzado(jugadores[(dealerIndex + 2) % n].asiento, estructura.ciegaGrande, TipoAporte.CIEGA_GRANDE)
        )
    }

    override fun determinarOrdenDeAccion(estado: EstadoMano): List<Int> {
        val n = estado.jugadores.size
        val inicio = if (estado.calle == Calle.PREFLOP) estado.dealerIndex + 3 else estado.dealerIndex + 1
        return (0 until n).map { estado.jugadores[(inicio + it) % n].asiento }
    }
}

enum class SentidoDeMano { ALTA, BAJA }

/**
 * Stud, Razz y Stud Hi-Lo: antes + bring-in en lugar de ciegas, y el primero en hablar depende de
 * las cartas visibles. El [sentido] distingue Razz (gana la mano visible más baja) del resto.
 */
class ApuestasStud(private val sentido: SentidoDeMano) : ModalidadDeApuestas {

    override fun estructuraDeApuestas(
        configuracion: ConfiguracionPartida,
        calle: Calle
    ): EstructuraDeApuestas {
        val grande = configuracion.ciegaGrande
        val apuesta = if (calle in CALLES_GRANDES) grande * 2 else grande
        return EstructuraDeApuestas(
            apuestaMinima = apuesta,
            ante = maxOf(1, grande / 4),
            bringIn = maxOf(1, grande / 2)
        )
    }

    override fun apuestasForzadas(
        jugadores: List<Jugador>,
        dealerIndex: Int,
        estructura: EstructuraDeApuestas
    ): List<AporteForzado> {
        val antes = jugadores.map { AporteForzado(it.asiento, estructura.ante, TipoAporte.ANTE) }
        val bringIn = AporteForzado(jugadorDeBringIn(jugadores).asiento, estructura.bringIn, TipoAporte.BRING_IN)
        return antes + bringIn
    }

    override fun determinarOrdenDeAccion(estado: EstadoMano): List<Int> {
        val jugadores = estado.jugadores
        val n = jugadores.size
        val primero: Jugador = if (estado.calle == Calle.TERCERA) {
            val bringIn = jugadorDeBringIn(jugadores.filter { it.estaEnJuego })
            jugadores[(jugadores.indexOfFirst { it.asiento == bringIn.asiento } + 1) % n]
        } else {
            mejorManoVisible(estado)
        }
        val inicio = jugadores.indexOfFirst { it.asiento == primero.asiento }
        return (0 until n).map { jugadores[(inicio + it) % n].asiento }
    }

    /** Alta: la carta visible más baja paga el bring-in. Razz: la más alta. Empata el palo (♣ < ♦ < ♥ < ♠). */
    private fun jugadorDeBringIn(jugadores: List<Jugador>): Jugador {
        fun carta(j: Jugador) = j.cartasBocaArriba().first()
        return if (sentido == SentidoDeMano.ALTA) {
            jugadores.minBy { ManoVisible.valorDeBringIn(carta(it), asBajo = false) }
        } else {
            jugadores.maxBy { ManoVisible.valorDeBringIn(carta(it), asBajo = true) }
        }
    }

    /** Mejor mano visible; si empatan, habla primero el más cercano a la izquierda del dealer. */
    private fun mejorManoVisible(estado: EstadoMano): Jugador {
        val n = estado.jugadores.size
        val candidatos = (1..n)
            .map { estado.jugadores[(estado.dealerIndex + it) % n] }
            .filter { it.estaEnJuego }
        var mejor = candidatos.firstOrNull() ?: return estado.jugadores.first()
        for (candidato in candidatos.drop(1)) {
            val comparacion = if (sentido == SentidoDeMano.ALTA) {
                ManoVisible.comparar(
                    ManoVisible.claveAlta(candidato.cartasBocaArriba()),
                    ManoVisible.claveAlta(mejor.cartasBocaArriba())
                )
            } else {
                -ManoVisible.comparar(
                    ManoVisible.claveBaja(candidato.cartasBocaArriba()),
                    ManoVisible.claveBaja(mejor.cartasBocaArriba())
                )
            }
            if (comparacion > 0) mejor = candidato
        }
        return mejor
    }

    private companion object {
        val CALLES_GRANDES = setOf(Calle.QUINTA, Calle.SEXTA, Calle.SEPTIMA)
    }
}

/** Compara manos parciales (1 a 4 cartas boca arriba), que los evaluadores de 5 cartas no cubren. */
object ManoVisible {

    private val ordenPalo = mapOf(Palo.TREBOLES to 0, Palo.DIAMANTES to 1, Palo.CORAZONES to 2, Palo.PICAS to 3)

    /** Clave de mano alta: grupos (cantidad, valor) de mayor a menor; con clave mayor la mano es mejor. */
    fun claveAlta(cartas: List<Carta>): List<Int> =
        cartas.groupingBy { it.rango.valor }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key })
            .flatMap { listOf(it.value, it.key) }

    /** Clave de mano baja (A = 1): sin pares primero y valores bajos; con clave menor la mano es mejor. */
    fun claveBaja(cartas: List<Carta>): List<Int> {
        val valores = cartas.map { if (it.rango == Rango.AS) 1 else it.rango.valor }
        return listOf(valores.size - valores.toSet().size) + valores.sortedDescending()
    }

    /** Valor para decidir el bring-in: rango y luego palo. */
    fun valorDeBringIn(carta: Carta, asBajo: Boolean): Int {
        val rango = if (asBajo && carta.rango == Rango.AS) 1 else carta.rango.valor
        return rango * 4 + ordenPalo.getValue(carta.palo)
    }

    fun comparar(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val c = a[i].compareTo(b[i])
            if (c != 0) return c
        }
        return a.size.compareTo(b.size)
    }
}
