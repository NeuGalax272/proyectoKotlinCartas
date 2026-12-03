package com.poker.horse.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poker.horse.ui.theme.AzulCheck
import com.poker.horse.ui.theme.MoradoAllIn
import com.poker.horse.ui.theme.NaranjaBet
import com.poker.horse.ui.theme.OroFichas
import com.poker.horse.ui.theme.RojoFold
import com.poker.horse.ui.theme.SuperficieOscura
import com.poker.horse.ui.theme.VerdeCall
import com.poker.horse.ui.theme.LineaSuperficie
import com.poker.horse.ui.theme.MarfilCarta
import com.poker.horse.ui.theme.TextoSecundario
import poker.modelo.Accion
import poker.modelo.Jugador

@Composable
fun PanelAccionesView(
    accionesLegales: Set<Accion>,
    jugadorHumano: Jugador?,
    esTurnoHumano: Boolean,
    apuestaMasAlta: Int,
    boteTotal: Int,
    onEjecutarAccion: (Accion) -> Unit,
    modifier: Modifier = Modifier,
    esLandscape: Boolean = false,
    jugadorEnTurno: Jugador? = null,
    calleEtiqueta: String = "",
    historialAcciones: List<String> = emptyList()
) {
    if (!esTurnoHumano || jugadorHumano == null) {
        Surface(
            modifier = if (esLandscape) modifier.fillMaxSize() else modifier.fillMaxWidth(),
            color = SuperficieOscura.copy(alpha = 0.95f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, LineaSuperficie)
        ) {
            BoxLoadingTurno(
                expandido = esLandscape,
                jugadorEnTurno = jugadorEnTurno,
                calleEtiqueta = calleEtiqueta,
                bote = boteTotal,
                historialAcciones = historialAcciones
            )
        }
        return
    }

    val pilaHumano = jugadorHumano.pila

    // Con apuestas de tamaño fijo, el motor dicta el monto exacto: la pantalla solo lo muestra.
    val accionBet = accionesLegales.filterIsInstance<Accion.Bet>().firstOrNull()
    val accionRaise = accionesLegales.filterIsInstance<Accion.Raise>().firstOrNull()

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SuperficieOscura,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, LineaSuperficie),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(if (esLandscape) 8.dp else 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Tu turno",
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                color = MarfilCarta,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            // Fila de botones principales filtrados por acciones legales
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // FOLD
                val accionFold = accionesLegales.firstOrNull { it is Accion.Fold }
                if (accionFold != null) {
                    BotonAccion(
                        texto = "Retirarse",
                        color = RojoFold,
                        modifier = Modifier.weight(1f)
                    ) {
                        onEjecutarAccion(accionFold)
                    }
                }

                // CHECK
                val accionCheck = accionesLegales.firstOrNull { it is Accion.Check }
                if (accionCheck != null) {
                    BotonAccion(
                        texto = "Pasar",
                        color = AzulCheck,
                        modifier = Modifier.weight(1f)
                    ) {
                        onEjecutarAccion(accionCheck)
                    }
                }

                // CALL
                val accionCall = accionesLegales.firstOrNull { it is Accion.Call }
                if (accionCall != null) {
                    BotonAccion(
                        texto = "Igualar\n$${(accionCall as Accion.Call).monto}",
                        color = VerdeCall,
                        modifier = Modifier.weight(1f)
                    ) {
                        onEjecutarAccion(accionCall)
                    }
                }

                // BET / RAISE (monto fijo definido por el motor)
                if (accionBet != null) {
                    BotonAccion(
                        texto = "Apostar\n$${accionBet.monto}",
                        color = NaranjaBet,
                        modifier = Modifier.weight(1.2f)
                    ) {
                        onEjecutarAccion(accionBet)
                    }
                } else if (accionRaise != null) {
                    BotonAccion(
                        texto = "Subir\n$${accionRaise.monto}",
                        color = NaranjaBet,
                        modifier = Modifier.weight(1.2f)
                    ) {
                        onEjecutarAccion(accionRaise)
                    }
                }

                // All-in
                val accionAllIn = accionesLegales.firstOrNull { it is Accion.AllIn }
                if (accionAllIn != null) {
                    BotonAccion(
                        texto = "All-in\n$${pilaHumano}",
                        color = MoradoAllIn,
                        modifier = Modifier.weight(1f)
                    ) {
                        onEjecutarAccion(accionAllIn)
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxLoadingTurno(
    expandido: Boolean,
    jugadorEnTurno: Jugador?,
    calleEtiqueta: String,
    bote: Int,
    historialAcciones: List<String>
) {
    Column(
        modifier = Modifier
            .then(if (expandido) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
            .padding(if (expandido) 20.dp else 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (expandido) {
            Spacer(Modifier.weight(1f))
            CircularProgressIndicator(color = OroFichas, strokeWidth = 3.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                text = jugadorEnTurno?.let { "Turno de ${it.nombre}" } ?: "La mano está avanzando",
                color = MarfilCarta,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (calleEtiqueta.isBlank()) "Esperando a los rivales" else "$calleEtiqueta · Bote ${'$'}$bote",
                color = TextoSecundario,
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 8.dp),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            historialAcciones.takeLast(4).forEach { accion ->
                Text(
                    text = accion,
                    color = TextoSecundario,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                )
            }
            Spacer(Modifier.weight(1f))
        } else {
        Text(
            text = "Esperando a los rivales",
            color = TextoSecundario,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        }
    }
}

@Composable
private fun BotonAccion(
    texto: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = color),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Text(
            text = texto,
            color = if (color == NaranjaBet) Color.Black else MarfilCarta,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            lineHeight = 12.sp,
            maxLines = 2
        )
    }
}
