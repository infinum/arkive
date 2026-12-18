package com.infinum.arkive.sample.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.infinum.arkive.annotations.ArkiveComposable
import com.infinum.arkive.sample.theme.PeakTheme
import com.infinum.arkive.samplelib.R

@Composable
fun TrailBlazeBadge(
    label: String,
    modifier: Modifier = Modifier,
) {
    val blaze = colorResource(R.color.trail_blaze)
    Row(
        modifier = modifier
            .background(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 6.dp, height = 12.dp)
                .background(color = blaze, shape = RoundedCornerShape(1.dp)),
        )
        Box(modifier = Modifier.size(6.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = blaze)
    }
}

@Preview
@ArkiveComposable(name = "Trail Blaze Badge", group = "Chips", tags = ["label"])
@Composable
internal fun PreviewTrailBlazeBadge() {
    PeakTheme {
        TrailBlazeBadge(label = "Red blaze")
    }
}
