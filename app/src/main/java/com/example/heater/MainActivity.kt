package com.example.heater

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

val TARGETS = listOf(20, 25, 30, 35, 40, 45)

class MainActivity : ComponentActivity() {
    private lateinit var torch: Torch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        torch = Torch(this)
        setContent {
            MaterialTheme(colorScheme = PremiumColors) {
                App(torch = torch, readTemp = { batteryTempC(this@MainActivity) })
            }
        }
    }

    // Leaving the app always stops the heating.
    override fun onStop() {
        super.onStop()
        Burner.off()
    }

    override fun onDestroy() {
        super.onDestroy()
        Burner.off()
        torch.release()
    }
}

/** Heating state lives above the tabs so switching tabs never loses it. */
class HeatState(initialTemp: Float) {
    var target by mutableIntStateOf(30)
    var running by mutableStateOf(false)
    var temp by mutableFloatStateOf(initialTemp)
    var startTemp by mutableFloatStateOf(initialTemp)
    var startMs by mutableLongStateOf(0L)
    var nowMs by mutableLongStateOf(0L)
    var turbo by mutableStateOf(false)
    var status by mutableStateOf("Выбери цель и запускай")

    fun start(torch: Torch) {
        if (temp >= target) {
            status = "Сейчас уже %.1f°C — выбери цель выше".format(temp)
            return
        }
        startTemp = temp
        startMs = System.currentTimeMillis()
        nowMs = startMs
        running = true
        status = "Разогреваю до $target°C"
        Burner.on()
        if (turbo) torch.set(true)
    }

    fun stop(msg: String, torch: Torch) {
        Burner.off()
        running = false
        status = msg
        if (turbo) torch.set(false)
    }

    fun tick(newTemp: Float, torch: Torch) {
        temp = newTemp
        nowMs = System.currentTimeMillis()
        if (!running) return
        when {
            !Burner.isRunning -> stop("Нагрев остановлен", torch)
            temp >= HARD_CAP_C -> stop("Защита: достигнут предел ${HARD_CAP_C.toInt()}°C", torch)
            temp >= target -> stop("Цель $target°C достигнута", torch)
        }
    }

    val progress: Float
        get() = if (running) {
            val span = (target - startTemp).coerceAtLeast(0.1f)
            ((temp - startTemp) / span).coerceIn(0f, 1f)
        } else {
            (temp / target).coerceIn(0f, 1f)
        }

    /** Estimated seconds left, or null while there is not enough data yet. */
    val etaSeconds: Float?
        get() {
            if (!running) return null
            val elapsed = (nowMs - startMs) / 1000f
            val gain = temp - startTemp
            if (elapsed < 10f || gain < 0.05f) return null
            return (target - temp) / (gain / elapsed)
        }
}

fun fmtEta(sec: Float): String {
    val s = sec.toInt().coerceAtLeast(0)
    return when {
        s >= 3600 -> "больше часа"
        else -> "%d мин %02d с".format(s / 60, s % 60)
    }
}

@Composable
fun App(torch: Torch, readTemp: () -> Float) {
    val heat = remember { HeatState(readTemp()) }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            heat.tick(readTemp(), torch)
            delay(1000)
        }
    }

    val tabs = listOf("🔥" to "Нагрев", "🔦" to "Фонарик", "📰" to "Хроника")

    Scaffold(
        containerColor = Ink,
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                tabs.forEachIndexed { i, (icon, label) ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(icon, fontSize = 22.sp) },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedTextColor = Gold,
                            unselectedTextColor = Mute,
                            indicatorColor = Color(0xFF3A2D0F)
                        )
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (tab) {
                0 -> HeatScreen(heat, torch)
                1 -> TorchScreen(torch)
                else -> NewsScreen()
            }
        }
    }
}

@Composable
fun ScreenTitle(small: String, big: String) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp)) {
        Text(small, color = Gold, fontSize = 12.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Bold)
        Text(big, color = Cream, fontSize = 30.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun HeatScreen(heat: HeatState, torch: Torch) {
    val window = (LocalContext.current as ComponentActivity).window

    // Keep the screen awake while heating; max brightness in turbo mode.
    DisposableEffect(heat.running) {
        if (heat.running) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(heat.running, heat.turbo) {
        if (heat.running && heat.turbo) {
            val a = window.attributes
            a.screenBrightness = 1f
            window.attributes = a
        }
        onDispose {
            val a = window.attributes
            a.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = a
        }
    }

    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0.2f, 0.55f,
        infiniteRepeatable<Float>(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseAlpha"
    )
    val animProgress by animateFloatAsState(heat.progress, tween(900), label = "progress")

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ScreenTitle("PHONE HEATER", "Нагрев")

        // Progress ring with glow
        Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                if (heat.running) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Ember.copy(alpha = pulse), Color.Transparent),
                            radius = size.minDimension / 2
                        )
                    )
                }
                val stroke = 20.dp.toPx()
                val inset = 34.dp.toPx()
                val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = PanelHigh, startAngle = 135f, sweepAngle = 270f, useCenter = false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                rotate(135f) {
                    drawArc(
                        brush = Brush.sweepGradient(listOf(Gold, Ember, Gold)),
                        startAngle = 0f, sweepAngle = 270f * animProgress, useCenter = false,
                        topLeft = topLeft, size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "%.1f°".format(heat.temp),
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (heat.temp >= HARD_CAP_C) MaterialTheme.colorScheme.error else Cream
                )
                Text("батарея сейчас", color = Mute, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text("цель ${heat.target}°C", color = Gold, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Linear progress bar
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${(animProgress * 100).toInt()}%", color = Cream, fontWeight = FontWeight.Bold)
                val eta = heat.etaSeconds
                Text(
                    when {
                        !heat.running -> "ожидание"
                        eta == null -> "считаю время…"
                        else -> "осталось ≈ ${fmtEta(eta)}"
                    },
                    color = Mute, fontSize = 14.sp
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().height(14.dp)
                    .clip(RoundedCornerShape(7.dp)).background(PanelHigh)
            ) {
                Box(
                    Modifier.fillMaxWidth(animProgress).fillMaxHeight()
                        .clip(RoundedCornerShape(7.dp))
                        .background(Brush.horizontalGradient(listOf(Gold, Ember)))
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Status
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel)
                .border(1.dp, PanelHigh, RoundedCornerShape(18.dp)).padding(16.dp)
        ) {
            Text(heat.status, color = Cream, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }

        Spacer(Modifier.height(20.dp))

        // Target selection
        Text("ЦЕЛЬ", color = Mute, fontSize = 12.sp, letterSpacing = 3.sp, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        TARGETS.chunked(3).forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { t ->
                    TargetPill(
                        t = t,
                        selected = heat.target == t,
                        enabled = !heat.running,
                        modifier = Modifier.weight(1f)
                    ) { heat.target = t }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Turbo switch
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel)
                .border(1.dp, PanelHigh, RoundedCornerShape(18.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Турбо", color = Cream, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Фонарик и максимальная яркость греют сильнее", color = Mute, fontSize = 13.sp)
            }
            Switch(
                checked = heat.turbo,
                onCheckedChange = { if (!heat.running) heat.turbo = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = DarkOnGold, checkedTrackColor = Gold,
                    uncheckedThumbColor = Mute, uncheckedTrackColor = PanelHigh
                )
            )
        }

        Spacer(Modifier.height(20.dp))

        // Main button
        val btnShape = RoundedCornerShape(22.dp)
        Box(
            Modifier.fillMaxWidth().height(66.dp).clip(btnShape)
                .background(
                    if (heat.running) Brush.horizontalGradient(listOf(Color(0xFF8E1B1B), Color(0xFFFF5A5F)))
                    else Brush.horizontalGradient(listOf(Gold, Ember))
                )
                .clickable {
                    if (heat.running) heat.stop("Нагрев остановлен", torch) else heat.start(torch)
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (heat.running) "СТОП" else "НАГРЕВ",
                fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp,
                color = if (heat.running) Color.White else DarkOnGold
            )
        }

        Spacer(Modifier.height(12.dp))
        Text(
            "Нагрев идёт, пока приложение открыто. Чтобы греть быстрее, включи «Турбо» и подключи зарядку. Автостоп при цели или ${HARD_CAP_C.toInt()}°C.",
            color = Mute, fontSize = 12.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun TargetPill(
    t: Int, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.height(56.dp).clip(shape)
            .background(
                if (selected) Brush.horizontalGradient(listOf(Gold, Ember))
                else Brush.horizontalGradient(listOf(Panel, Panel))
            )
            .border(1.dp, if (selected) Color.Transparent else PanelHigh, shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "$t°",
            fontSize = 20.sp, fontWeight = FontWeight.Bold,
            color = if (selected) DarkOnGold else if (enabled) Cream else Mute
        )
    }
}

@Composable
fun TorchScreen(torch: Torch) {
    val glow by animateFloatAsState(if (torch.on) 0.55f else 0f, tween(400), label = "torchGlow")

    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ScreenTitle("PHONE HEATER", "Фонарик")
        Spacer(Modifier.height(24.dp))

        Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Gold.copy(alpha = glow), Color.Transparent),
                        radius = size.minDimension / 2
                    )
                )
            }
            Box(
                Modifier.size(160.dp).clip(CircleShape)
                    .background(
                        if (torch.on) Brush.linearGradient(listOf(Gold, Ember))
                        else Brush.linearGradient(listOf(PanelHigh, Panel))
                    )
                    .border(2.dp, if (torch.on) Gold else Mute.copy(alpha = 0.4f), CircleShape)
                    .clickable(enabled = torch.available) { torch.set(!torch.on) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (torch.on) "ВКЛ" else "ВЫКЛ",
                    fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp,
                    color = if (torch.on) DarkOnGold else Mute
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            when {
                !torch.available -> "На этом устройстве нет вспышки"
                torch.on -> "Фонарик включён"
                else -> "Нажми на круг, чтобы включить"
            },
            color = Cream, fontSize = 18.sp, fontWeight = FontWeight.Medium
        )

        if (torch.available && torch.maxLevel > 1) {
            Spacer(Modifier.height(24.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel)
                    .border(1.dp, PanelHigh, RoundedCornerShape(18.dp)).padding(16.dp)
            ) {
                Text("Яркость", color = Cream, fontWeight = FontWeight.Bold)
                Slider(
                    value = torch.level.toFloat(),
                    onValueChange = {
                        torch.level = it.toInt().coerceAtLeast(1)
                        if (torch.on) torch.set(true)
                    },
                    valueRange = 1f..torch.maxLevel.toFloat(),
                    steps = (torch.maxLevel - 2).coerceAtLeast(0),
                    colors = SliderDefaults.colors(
                        thumbColor = Gold, activeTrackColor = Gold, inactiveTrackColor = PanelHigh
                    )
                )
            }
        }
    }
}

@Composable
fun NewsScreen() {
    val decades = listOf(0 to "Все", 2020 to "2020-е", 2010 to "2010-е", 2000 to "2000-е",
        1990 to "90-е", 1980 to "80-е", 1970 to "70-е")
    var decade by rememberSaveable { mutableIntStateOf(0) }
    val shown = NEWS.filter { decade == 0 || it.year / 10 * 10 == decade }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        ScreenTitle("ХРОНИКА", "Израиль, 50 лет")

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            decades.forEach { (d, label) ->
                val sel = decade == d
                val shape = RoundedCornerShape(50)
                Box(
                    Modifier.clip(shape)
                        .background(if (sel) Gold else Panel)
                        .border(1.dp, if (sel) Color.Transparent else PanelHigh, shape)
                        .clickable { decade = d }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(label, color = if (sel) DarkOnGold else Cream, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shown) { n ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel)
                        .border(1.dp, PanelHigh, RoundedCornerShape(20.dp)).padding(16.dp)
                ) {
                    Text(n.label, color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(n.title, color = Cream, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(n.text, color = Mute, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
            item {
                Text(
                    "Это встроенная хроника ключевых событий, а не живая лента. Последние пункты составлены по Al Jazeera и NEWSru.co.il на декабрь 2026.",
                    color = Mute, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
    }
}
