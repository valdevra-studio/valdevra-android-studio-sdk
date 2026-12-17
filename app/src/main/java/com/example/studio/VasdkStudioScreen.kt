package com.example.studio

import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.valdevra.vas.ui.VasdkAlignment
import com.valdevra.vas.ui.VasdkHostView
import com.valdevra.vas.ui.VasdkModifier
import com.valdevra.vas.ui.VasdkTheme
import com.valdevra.vas.ui.vasdkUi

enum class StudioTab(val labelRes: Int, val icon: ImageVector, val testTag: String) {
  RUNTIME(R.string.tab_runtime, Icons.Filled.Memory, "tab_runtime"),
  NATIVE_UI(R.string.tab_native_ui, Icons.Filled.Layers, "tab_native_ui"),
  DATA_CRYPTO(R.string.tab_data_crypto, Icons.Filled.Storage, "tab_data_crypto"),
  ARCH_NET(R.string.tab_arch_net, Icons.Filled.Hub, "tab_arch_net"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VasdkStudioScreen(
  state: VasdkStudioUiState,
  viewModel: VasdkStudioViewModel,
) {
  var selectedTab by rememberSaveable { mutableStateOf(StudioTab.RUNTIME) }

  if (selectedTab != StudioTab.RUNTIME) {
    BackHandler { selectedTab = StudioTab.RUNTIME }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      topBar = {
        TopAppBar(
          title = {
            Column {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                  color = MaterialTheme.colorScheme.primary,
                  shape = RoundedCornerShape(8.dp),
                ) {
                  Text(
                    text = stringResource(R.string.app_short_name),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = stringResource(R.string.app_name),
                  style = MaterialTheme.typography.titleMedium,
                  maxLines = 1,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                  color = MaterialTheme.colorScheme.primaryContainer,
                  shape = RoundedCornerShape(999.dp),
                ) {
                  Text(
                    text = "v${state.sdkVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                  )
                }
              }
              Text(
                text = "Build Native. Build Independently. Build with Valdevra.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          },
          actions = {
            IconButton(
              onClick = { viewModel.refreshDiagnostics() },
              modifier = Modifier.testTag("refresh_diagnostics_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.cd_refresh_diagnostics),
              )
            }
            IconButton(
              onClick = { viewModel.toggleAppTheme() },
              modifier = Modifier.testTag("toggle_theme_button"),
            ) {
              Icon(
                imageVector = if (state.darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                contentDescription = stringResource(R.string.cd_toggle_theme),
              )
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
          ),
        )
      },
      bottomBar = {
        if (!useRail) {
          NavigationBar(
            windowInsets = WindowInsets.navigationBars,
            containerColor = MaterialTheme.colorScheme.surface,
          ) {
            StudioTab.entries.forEach { tab ->
              NavigationBarItem(
                selected = selectedTab == tab,
                onClick = { selectedTab = tab },
                icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                label = { Text(stringResource(tab.labelRes)) },
                modifier = Modifier.testTag(tab.testTag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useRail) {
          NavigationRail(
            modifier = Modifier.fillMaxHeight(),
            containerColor = MaterialTheme.colorScheme.surface,
          ) {
            StudioTab.entries.forEach { tab ->
              NavigationRailItem(
                selected = selectedTab == tab,
                onClick = { selectedTab = tab },
                icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                label = { Text(stringResource(tab.labelRes)) },
                modifier = Modifier.testTag(tab.testTag),
              )
            }
          }
        }

        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
          contentAlignment = Alignment.TopCenter,
        ) {
          val contentModifier = Modifier
            .fillMaxSize()
            .widthIn(max = 780.dp)

          AnimatedContent(
            targetState = selectedTab,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "studio_tab_transition",
          ) { tab ->
            when (tab) {
              StudioTab.RUNTIME -> RuntimeTab(state, viewModel, contentModifier)
              StudioTab.NATIVE_UI -> NativeUiTab(state, viewModel, contentModifier)
              StudioTab.DATA_CRYPTO -> DataCryptoTab(state, viewModel, contentModifier)
              StudioTab.ARCH_NET -> ArchNetTab(state, viewModel, contentModifier)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RuntimeTab(
  state: VasdkStudioUiState,
  viewModel: VasdkStudioViewModel,
  modifier: Modifier,
) {
  val pulseTransition = rememberInfiniteTransition(label = "pulse")
  val pulseAlpha by pulseTransition.animateFloat(
    initialValue = 0.45f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
    label = "pulse_alpha",
  )

  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(228.dp)
          .clip(RoundedCornerShape(24.dp))
          .border(
            1.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
            RoundedCornerShape(24.dp),
          ),
      ) {
        Image(
          painter = painterResource(id = R.drawable.img_vasdk_hero_banner),
          contentDescription = "VASDK architectural prism banner",
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.horizontalGradient(
                colors = listOf(
                  Color(0xF2070D19),
                  Color(0xCC0B1120),
                  Color(0x660B1120),
                ),
              ),
            ),
        )
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier
                .size(9.dp)
                .alpha(pulseAlpha)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.tertiary),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "RUNTIME ${state.runtimeState.name}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }

          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Bootstrap in ${"%.2f".format(state.startupMs)} ms",
              style = MaterialTheme.typography.headlineMedium,
              color = Color.White,
            )
            Text(
              text = "VAS — Valdevra Android Studio SDK • com.valdevra.vas",
              style = MaterialTheme.typography.bodyMedium,
              color = Color(0xFFCBD5E1),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            HeroKpiChip("${state.modules.size} Modules")
            HeroKpiChip("0 Ext Deps")
            HeroKpiChip("API 24–36")
          }
        }
      }
    }

    item {
      ProCard {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("SDK Self-Verification Suite", style = MaterialTheme.typography.titleMedium)
              Text(
                text = if (state.verificationResults.isEmpty()) {
                  "Execute live checks across all 14 VAS modules"
                } else {
                  val passed = state.verificationResults.count { it.passed }
                  "$passed/${state.verificationResults.size} modules verified live"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Button(
              onClick = { viewModel.verifyAllSdkModules() },
              enabled = !state.isVerifying,
              shape = RoundedCornerShape(14.dp),
              colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
              modifier = Modifier.testTag("verify_all_sdk_button"),
            ) {
              Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (state.isVerifying) "Verifying..." else "Verify All")
            }
          }

          AnimatedVisibility(visible = state.verificationResults.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              state.verificationResults.forEach { check ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = if (check.passed) Icons.Filled.CheckCircle else Icons.Filled.Error,
                    contentDescription = if (check.passed) "Passed" else "Failed",
                    tint = if (check.passed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(10.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(check.moduleId, style = MaterialTheme.typography.labelLarge)
                    Text(
                      text = check.detail,
                      fontFamily = JetBrainsMonoFontFamily,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Text(
                    text = "${"%.2f".format(check.durationMs)} ms",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }
          }
        }
      }
    }

    item {
      SectionHeader("Initialized Modules (${state.modules.size})")
    }

    items(state.modules, key = { it.id }) { mod ->
      ProCard {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(text = mod.id, style = MaterialTheme.typography.titleMedium)
            Text(
              text = if (mod.dependencies.isEmpty()) "Independent core • zero upstream deps" else "Depends on: ${mod.dependencies.joinToString()}",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = "v${mod.version}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }
    }

    state.deviceProfile?.let { profile ->
      item {
        SectionHeader("Device & Capability Profile")
        Spacer(modifier = Modifier.height(6.dp))
        ProCard {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text("${profile.manufacturer} ${profile.model} (API ${profile.apiLevel})", style = MaterialTheme.typography.titleMedium)
            Text(
              "Window Class: ${profile.windowSizeClass} (${profile.screenWidthDp}x${profile.screenHeightDp} dp)",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              "Hardware: Camera=${profile.hasCamera} • BT=${profile.hasBluetooth} • NFC=${profile.hasNfc}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.healthSummary.isNotBlank()) {
              Text(
                text = "SDK Health: ${state.healthSummary}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }
    }

    item {
      SectionHeader("VasdkLogger Ring Buffer (${state.logs.size})")
      Spacer(modifier = Modifier.height(6.dp))
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          state.logs.take(8).forEach { entry ->
            Text(
              text = "[${entry.level.label}/${entry.tag}] ${entry.message}",
              fontFamily = JetBrainsMonoFontFamily,
              style = MaterialTheme.typography.labelSmall,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun NativeUiTab(
  state: VasdkStudioUiState,
  viewModel: VasdkStudioViewModel,
  modifier: Modifier,
) {
  val amberNightTheme = remember {
    VasdkTheme.Dark.copy(
      colors = VasdkTheme.Dark.colors.copy(
        primary = AndroidColor.parseColor("#F59E0B"),
        onPrimary = AndroidColor.parseColor("#271102"),
        secondary = AndroidColor.parseColor("#38BDF8"),
        background = AndroidColor.parseColor("#110E0B"),
        surface = AndroidColor.parseColor("#1C1611"),
        surfaceVariant = AndroidColor.parseColor("#292018"),
        border = AndroidColor.parseColor("#443528"),
      ),
    )
  }

  val activeVasdkTheme = when (state.nativeThemePreset) {
    1 -> VasdkTheme.Light
    2 -> amberNightTheme
    else -> VasdkTheme.Dark
  }

  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      SectionHeader("Independent :vasdk-ui Pro Canvas Engine")
      Text(
        text = "Rendered directly by VAS's own VasdkHostView, layout engine, radial gauges, and Bezier sparkline charts on android.graphics.Canvas.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        listOf("Obsidian", "Daylight", "Amber").forEachIndexed { idx, label ->
          FilterChip(
            selected = state.nativeThemePreset == idx,
            onClick = { viewModel.selectNativeThemePreset(idx) },
            label = { Text(label) },
            modifier = Modifier.testTag("native_preset_$idx"),
          )
        }
        Spacer(modifier = Modifier.weight(1f))
        OutlinedButton(
          onClick = { viewModel.resetNativeCounter() },
          modifier = Modifier.testTag("native_ui_reset_button"),
        ) {
          Text("Reset")
        }
      }
    }

    item {
      AndroidView(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(22.dp))
          .border(
            1.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
            RoundedCornerShape(22.dp),
          )
          .testTag("vasdk_native_host_view"),
        factory = { ctx ->
          VasdkHostView(ctx).apply {
            setTheme(activeVasdkTheme)
            bindState(viewModel.nativeCanvasState) { model, theme ->
              buildProNativeDemoTree(model, theme, viewModel)
            }
          }
        },
        update = { host ->
          host.setTheme(activeVasdkTheme)
          host.post {
            val dump = host.inspectTree()
            if (dump != state.nativeTreeDump) {
              viewModel.updateTreeDump(dump)
            }
          }
        },
      )
    }

    if (state.nativeTreeDump.isNotBlank()) {
      item {
        SectionHeader("Live VasdkNode Layout Tree Inspector")
        Spacer(modifier = Modifier.height(6.dp))
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = state.nativeTreeDump,
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(12.dp),
          )
        }
      }
    }
  }
}

private fun buildProNativeDemoTree(
  model: NativeCanvasModel,
  theme: VasdkTheme,
  viewModel: VasdkStudioViewModel,
) = vasdkUi(
  modifier = VasdkModifier.Empty
    .fillMaxWidth()
    .background(theme.colors.background)
    .padding(16f),
  spacingDp = 12f,
) {
  row(modifier = VasdkModifier.Empty.fillMaxWidth(), spacingDp = 8f) {
    badge(text = "VAS CANVAS PRO", accentColor = theme.colors.primary)
    spacer(modifier = VasdkModifier.Empty.weight(1f))
    badge(text = "ZERO COMPOSE", accentColor = theme.colors.secondary)
  }

  gradientCard(modifier = VasdkModifier.Empty.fillMaxWidth().padding(16f)) {
    row(
      modifier = VasdkModifier.Empty.fillMaxWidth(),
      spacingDp = 14f,
      alignment = VasdkAlignment.CENTER,
    ) {
      radialGauge(
        progress = model.counter / 20f,
        centerText = "${(model.counter * 5)}%",
        subtitle = "LOAD",
        sizeDp = 88f,
      )
      column(modifier = VasdkModifier.Empty.weight(1f), spacingDp = 4f) {
        text(
          value = "Live Telemetry Level ${model.counter}/20",
          style = theme.typography.title,
        )
        text(
          value = "Cubic Bezier spline + gradient arc gauge rendered natively on Canvas.",
          style = theme.typography.body,
          muted = true,
        )
      }
    }
    spacer(heightDp = 10f)
    sparkline(points = model.series, heightDp = 76f)
    spacer(heightDp = 6f)
    progressBar(progress = model.counter / 20f, heightDp = 8f)
    spacer(heightDp = 8f)
    row(
      modifier = VasdkModifier.Empty.fillMaxWidth(),
      spacingDp = 10f,
      alignment = VasdkAlignment.CENTER,
    ) {
      switch(
        checked = model.switchOn,
        modifier = VasdkModifier.Empty.semantics("Canvas Stream Toggle", "native_switch"),
      ) { on ->
        viewModel.toggleNativeSwitch(on)
      }
      slider(
        value = model.sliderLevel,
        modifier = VasdkModifier.Empty.weight(1f).semantics("Canvas Gain Slider", "native_slider"),
      ) { v ->
        viewModel.updateNativeSlider(v)
      }
      badge(
        text = if (model.switchOn) "LIVE" else "PAUSED",
        accentColor = if (model.switchOn) theme.colors.success else theme.colors.warning,
      )
    }
    spacer(heightDp = 6f)
    textInput(
      value = model.noteText,
      placeholder = "Native IME label...",
      modifier = VasdkModifier.Empty.fillMaxWidth().semantics("Native canvas note", "native_text_input"),
    ) { updated ->
      viewModel.updateNativeNote(updated)
    }
  }

  row(
    modifier = VasdkModifier.Empty.fillMaxWidth(),
    spacingDp = 10f,
    alignment = VasdkAlignment.CENTER,
  ) {
    button(
      label = "- Step",
      primary = false,
      modifier = VasdkModifier.Empty.weight(1f).semantics("Decrease telemetry", "native_dec_btn"),
    ) {
      viewModel.stepNativeCounter(-1)
    }
    button(
      label = "+ Pulse Signal",
      primary = true,
      modifier = VasdkModifier.Empty.weight(1.4f).semantics("Increase telemetry", "native_inc_btn"),
    ) {
      viewModel.stepNativeCounter(1)
    }
  }

  card(modifier = VasdkModifier.Empty.fillMaxWidth().padding(12f)) {
    text(
      value = "Virtualized VasdkLazyColumn (1000 items • viewport-only)",
      style = theme.typography.label,
      color = theme.colors.secondary,
    )
    lazyColumn(
      itemCount = 1000,
      estimatedItemHeightDp = 30f,
      spacingDp = 4f,
      modifier = VasdkModifier.Empty.fillMaxWidth().height(98f).semantics("Virtualized feed", "native_lazy_list"),
    ) { idx ->
      row(modifier = VasdkModifier.Empty.fillMaxWidth(), spacingDp = 8f) {
        badge(text = "#${idx + 1}", accentColor = theme.colors.primary)
        text(
          value = "Frame #${idx + 1} • Signal ${((idx * 7 + model.counter * 5) % 97) + 3}%",
          style = theme.typography.body,
          muted = true,
        )
      }
    }
  }
}

@Composable
private fun DataCryptoTab(
  state: VasdkStudioUiState,
  viewModel: VasdkStudioViewModel,
  modifier: Modifier,
) {
  var titleInput by rememberSaveable { mutableStateOf("") }
  var payloadInput by rememberSaveable { mutableStateOf("") }
  var cryptoInput by rememberSaveable { mutableStateOf(state.cryptoPlaintext) }

  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      SectionHeader(":vasdk-security — AES-256-GCM & SHA-256")
      Spacer(modifier = Modifier.height(6.dp))
      ProCard {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(modifier = Modifier.width(8.dp))
            Text(state.cryptoSourceLabel, style = MaterialTheme.typography.titleMedium)
          }
          OutlinedTextField(
            value = cryptoInput,
            onValueChange = { cryptoInput = it },
            label = { Text("Plaintext payload") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("crypto_plaintext_input"),
          )
          Button(
            onClick = { viewModel.runCryptoDemo(cryptoInput) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("crypto_encrypt_button"),
          ) {
            Text("Encrypt, Decrypt & Hash")
          }
          Text(
            text = "Ciphertext: ${state.cryptoCiphertext.take(44)}...",
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
          )
          Text(
            text = "Decrypted: ${state.cryptoDecrypted}",
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
          )
          Text(
            text = "SHA-256: ${state.cryptoSha256.take(36)}...",
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    item {
      SectionHeader(":vasdk-data — VasdkDatabase SQLite Engine")
      Spacer(modifier = Modifier.height(6.dp))
      ProCard {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = titleInput,
            onValueChange = { titleInput = it },
            label = { Text("Record title") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("db_title_input"),
          )
          OutlinedTextField(
            value = payloadInput,
            onValueChange = { payloadInput = it },
            label = { Text("Payload note") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("db_payload_input"),
          )
          Button(
            onClick = {
              viewModel.insertRecord(titleInput, payloadInput)
              titleInput = ""
              payloadInput = ""
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("db_insert_button"),
          ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Insert into SQLite")
          }
        }
      }
    }

    items(state.records, key = { it.id }) { rec ->
      ProCard {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(rec.title, style = MaterialTheme.typography.titleMedium)
            Text(
              rec.payload,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(
            onClick = { viewModel.deleteRecord(rec.id) },
            modifier = Modifier.testTag("delete_record_${rec.id}"),
          ) {
            Icon(Icons.Filled.Delete, contentDescription = "Delete record ${rec.title}")
          }
        }
      }
    }
  }
}

@Composable
private fun ArchNetTab(
  state: VasdkStudioUiState,
  viewModel: VasdkStudioViewModel,
  modifier: Modifier,
) {
  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      SectionHeader(":vasdk-network — HttpURLConnection & Interceptors")
      Spacer(modifier = Modifier.height(6.dp))
      ProCard {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = "Active Transport: ${state.connectivityTransport}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          Button(
            onClick = { viewModel.runLoopbackNetworkBenchmark() },
            enabled = !state.isNetworkRunning,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("network_benchmark_button"),
          ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (state.isNetworkRunning) "Executing..." else "Run Loopback HTTP Test")
          }
          Text(
            text = state.networkStatus,
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
          )
        }
      }
    }

    item {
      SectionHeader(":vasdk-architecture — VasdkNavigator Back Stack (${state.navStack.size})")
      Spacer(modifier = Modifier.height(6.dp))
      ProCard {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
              onClick = { viewModel.triggerDeepLink("vasdk-ui") },
              modifier = Modifier.testTag("nav_deeplink_button"),
            ) {
              Text("Deep Link")
            }
            FilledTonalButton(
              onClick = { viewModel.pushNavRoute("studio/inspector") },
              modifier = Modifier.testTag("nav_push_button"),
            ) {
              Text("Push Route")
            }
            OutlinedButton(
              onClick = { viewModel.popNavRoute() },
              enabled = state.navStack.size > 1,
              modifier = Modifier.testTag("nav_pop_button"),
            ) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
              Spacer(modifier = Modifier.width(4.dp))
              Text("Pop")
            }
          }
          state.navStack.asReversed().forEachIndexed { idx, entry ->
            val argSummary = if (entry.arguments.isEmpty()) "" else " ${entry.arguments}"
            Text(
              text = "${if (idx == 0) "->" else "  "} ${entry.route}$argSummary",
              fontFamily = JetBrainsMonoFontFamily,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal,
            )
          }
        }
      }
    }

    item {
      SectionHeader(":vasdk-architecture — VasdkContainer DI Bindings")
      Spacer(modifier = Modifier.height(6.dp))
      ProCard {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          state.diBindings.forEach { binding ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(binding.key, style = MaterialTheme.typography.bodyMedium)
              }
              Text(
                text = binding.scope.name,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun HeroKpiChip(label: String) {
  Surface(
    color = Color(0xCC0F172A),
    shape = RoundedCornerShape(999.dp),
    modifier = Modifier.border(0.75.dp, Color(0x6638BDF8), RoundedCornerShape(999.dp)),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = Color(0xFFE0F2FE),
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun ProCard(content: @Composable () -> Unit) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier
      .fillMaxWidth()
      .border(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
        shape = RoundedCornerShape(16.dp),
      ),
  ) {
    content()
  }
}

@Composable
private fun SectionHeader(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.onBackground,
  )
}
