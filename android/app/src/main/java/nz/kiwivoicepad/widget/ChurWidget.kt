package nz.kiwivoicepad.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import nz.kiwivoicepad.MainActivity
import nz.kiwivoicepad.R
import nz.kiwivoicepad.ui.theme.DarkOnPrimaryAccent
import nz.kiwivoicepad.ui.theme.DarkOnSurface
import nz.kiwivoicepad.ui.theme.DarkPrimaryAccent
import nz.kiwivoicepad.ui.theme.DarkSurface
import nz.kiwivoicepad.ui.theme.LightOnPrimaryAccent
import nz.kiwivoicepad.ui.theme.LightOnSurface
import nz.kiwivoicepad.ui.theme.LightPrimaryAccent
import nz.kiwivoicepad.ui.theme.LightSurface

class ChurWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_1X1, WIDE_2X1),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val launchIntent = MainActivity.createWidgetLaunchIntent(context)
        provideContent {
            GlanceTheme {
                ChurWidgetContent(launchIntent = launchIntent)
            }
        }
    }

    private companion object {
        val COMPACT_1X1 = DpSize(56.dp, 56.dp)
        val WIDE_2X1 = DpSize(120.dp, 56.dp)
    }
}

@Composable
private fun ChurWidgetContent(
    launchIntent: Intent,
) {
    val context = LocalContext.current
    val size = LocalSize.current
    val isCompact = size.width < 100.dp

    val surfaceColors = ColorProvider(day = LightSurface, night = DarkSurface)
    val textColors = ColorProvider(day = LightOnSurface, night = DarkOnSurface)
    val accentColors = ColorProvider(day = LightPrimaryAccent, night = DarkPrimaryAccent)
    val onAccentColors = ColorProvider(day = LightOnPrimaryAccent, night = DarkOnPrimaryAccent)

    val label = context.getString(R.string.widget_chur_label)
    val cdText = context.getString(R.string.cd_widget_chur)

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(20.dp)
            .background(surfaceColors)
            .clickable(onClick = actionStartActivity(launchIntent))
            .semantics { contentDescription = cdText }
            .padding(horizontal = if (isCompact) 6.dp else 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isCompact) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(28.dp)
                        .cornerRadius(14.dp)
                        .background(accentColors),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_mic),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(onAccentColors),
                        modifier = GlanceModifier.size(16.dp),
                    )
                }
                Spacer(modifier = GlanceModifier.height(3.dp))
                Text(
                    text = label,
                    style = TextStyle(
                        color = textColors,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(38.dp)
                        .cornerRadius(19.dp)
                        .background(accentColors),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_mic),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(onAccentColors),
                        modifier = GlanceModifier.size(20.dp),
                    )
                }
                Spacer(modifier = GlanceModifier.width(10.dp))
                Text(
                    text = label,
                    style = TextStyle(
                        color = textColors,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}
