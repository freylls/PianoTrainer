package com.example.pianotrainer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pianotrainer.model.MusicalNote

@Composable
fun SheetMusicCanvas(
    note: MusicalNote?,
    highlightColor: Color = Color.Black,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(240.dp)
    ) {
        val lineSpacing = 14.dp.toPx()
        val halfStep = lineSpacing / 2f
        val middleCY = size.height / 2f
        val staffStartX = 40.dp.toPx()
        val staffEndX = size.width - 40.dp.toPx()

        // Draw Treble Staff (5 lines above Middle C: E4, G4, B4, D5, F5 -> steps 2, 4, 6, 8, 10)
        for (step in listOf(2, 4, 6, 8, 10)) {
            val y = middleCY - (step * halfStep)
            drawLine(Color.DarkGray, Offset(staffStartX, y), Offset(staffEndX, y), strokeWidth = 2f)
        }

        // Draw Bass Staff (5 lines below Middle C: A3, F3, D3, B2, G2 -> steps -2, -4, -6, -8, -10)
        for (step in listOf(-2, -4, -6, -8, -10)) {
            val y = middleCY - (step * halfStep)
            drawLine(Color.DarkGray, Offset(staffStartX, y), Offset(staffEndX, y), strokeWidth = 2f)
        }

        // Draw Clef Labels
        drawText(
            textMeasurer = textMeasurer,
            text = "𝄞",
            topLeft = Offset(staffStartX + 8f, middleCY - 9.5f * halfStep),
            style = TextStyle(fontSize = 44.sp, color = Color.DarkGray)
        )
        drawText(
            textMeasurer = textMeasurer,
            text = "𝄢",
            topLeft = Offset(staffStartX + 8f, middleCY + 2f * halfStep),
            style = TextStyle(fontSize = 36.sp, color = Color.DarkGray)
        )

        // Draw Target Note
        note?.let { target ->
            val noteX = size.width / 2f + 20.dp.toPx()
            val noteY = middleCY - (target.staffStepFromC4 * halfStep)

            drawLedgerLines(target.staffStepFromC4, noteX, middleCY, halfStep)

            // Draw Sharp Sign if needed
            if (target.isSharp) {
                drawText(
                    textMeasurer = textMeasurer,
                    text = "♯",
                    topLeft = Offset(noteX - 38.dp.toPx(), noteY - 16.dp.toPx()),
                    style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = highlightColor)
                )
            }

            // Draw Notehead Oval
            drawOval(
                color = highlightColor,
                topLeft = Offset(noteX - 11.dp.toPx(), noteY - 7.dp.toPx()),
                size = Size(22.dp.toPx(), 14.dp.toPx())
            )

            // Draw Stem
            val stemUp = target.staffStepFromC4 < 6
            val stemX = if (stemUp) noteX + 10.dp.toPx() else noteX - 10.dp.toPx()
            val stemEndY = if (stemUp) noteY - 42.dp.toPx() else noteY + 42.dp.toPx()
            drawLine(
                color = highlightColor,
                start = Offset(stemX, noteY),
                end = Offset(stemX, stemEndY),
                strokeWidth = 3f
            )
        }
    }
}

private fun DrawScope.drawLedgerLines(step: Int, noteX: Float, middleCY: Float, halfStep: Float) {
    val ledgerHalfWidth = 18.dp.toPx()
    // Middle C ledger line
    if (step == 0) {
        drawLine(Color.Black, Offset(noteX - ledgerHalfWidth, middleCY), Offset(noteX + ledgerHalfWidth, middleCY), 2.5f)
    }
    // Ledger lines above Treble staff (steps 12, 14...)
    if (step >= 12) {
        for (s in 12..step step 2) {
            val y = middleCY - (s * halfStep)
            drawLine(Color.Black, Offset(noteX - ledgerHalfWidth, y), Offset(noteX + ledgerHalfWidth, y), 2.5f)
        }
    }
    // Ledger lines below Bass staff (steps -12, -14...)
    if (step <= -12) {
        for (s in -12 downTo step step -2) {
            val y = middleCY - (s * halfStep)
            drawLine(Color.Black, Offset(noteX - ledgerHalfWidth, y), Offset(noteX + ledgerHalfWidth, y), 2.5f)
        }
    }
}
