package com.nzm.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzm.wallet.abi.SelectorLookup
import com.nzm.wallet.ui.theme.Dim
import com.nzm.wallet.ui.theme.Tint

@Composable
fun GuessInfo(g: SelectorLookup.Guess) {
    Column {
        Text("Looks like", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Tint.Violet.fg)
        Text(
            g.signature.substringBefore('('),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        g.risks.forEach {
            Text(
                it,
                fontSize = 13.sp,
                color = Dim.Danger,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        val args = g.args
        if (args == null) {
            Text(
                "Arguments could not be decoded. Check the call data under Advanced details.",
                fontSize = 13.sp, color = Dim.Mid, modifier = Modifier.padding(top = 6.dp)
            )
        } else {
            args.take(8).forEach { (type, value) ->
                Text(
                    type,
                    fontSize = 12.sp,
                    color = Dim.Mid,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Text(value, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
            }
            if (args.size > 8) Text("+ ${args.size - 8} more", fontSize = 12.sp, color = Dim.Mid)
        }
        if (g.others > 0) {
            Text(
                "${g.others} other ${if (g.others == 1) "name shares" else "names share"} this selector.",
                fontSize = 12.sp, color = Dim.Mid, modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
fun GuessBox(g: SelectorLookup.Guess) = Box(
    Modifier
        .padding(top = 12.dp)
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(Dim.Card)
        .padding(horizontal = 14.dp, vertical = 10.dp)
) { GuessInfo(g) }
