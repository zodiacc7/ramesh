package com.ramesh.sms.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ramesh.sms.R
import com.ramesh.sms.theme.PillShape
import com.ramesh.sms.util.SmsEncoding

@Composable
fun SmsSegmentCounter(
    text: String,
    modifier: Modifier = Modifier
) {
    if (text.isEmpty()) return

    // Septets really consumed (GSM-7 escapes count twice) and the capacity of a segment once the
    // message is concatenated and the header eats into the payload.
    val plan = SmsEncoding.plan(text)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = PillShape,
            color = if (plan.segments > 1) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            modifier = Modifier.padding(bottom = 4.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.comp_segment_counter,
                    plan.units,
                    plan.segmentCapacity,
                    plan.segments,
                    stringResource(if (plan.isUnicode) R.string.comp_unicode else R.string.comp_gsm7)
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (plan.segments > 1) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.outline
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}
