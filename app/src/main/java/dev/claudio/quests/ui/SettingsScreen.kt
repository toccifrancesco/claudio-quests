package dev.claudio.quests.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.claudio.quests.data.QuestsSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.claudio.cloud.Choices
import dev.claudio.cloud.CloudState
import dev.claudio.quests.data.QuestType
import dev.claudio.quests.domain.DateStyle
import dev.claudio.design.BackGlyph
import dev.claudio.design.BackupLine
import dev.claudio.design.BackupPanel
import dev.claudio.design.SettingsRow
import dev.claudio.design.TeButton
import dev.claudio.design.TeColors
import dev.claudio.design.TeLabel
import dev.claudio.design.TeShape
import dev.claudio.design.TeType
import dev.claudio.design.quietClickable
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

private enum class Category(val title: String) { Colors("colors"), List("quests and dates"), Backup("backup") }

/** The first page lists the categories; each opens its own. */
@Composable
fun SettingsScreen(
    vm: QuestsViewModel,
    settings: QuestsSettings,
    backupMessage: String?,
    onBack: () -> Unit,
) {
    var category by rememberSaveable { mutableStateOf<Category?>(null) }
    val back = { if (category == null) onBack() else { category = null; vm.clearBackupMessage() } }
    BackHandler(onBack = back)
    var confirmRestore by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(0) }
    val cloud by vm.cloud.collectAsStateWithLifecycle()
    LaunchedEffect(backupMessage, cloud) { count = vm.questCount() }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(uri)
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        confirmRestore = false
        if (uri != null) vm.restoreCsv(uri)
    }

    val scroll = remember(category) { ScrollState(0) }
    // The restore confirmation opens at the bottom of the page: bring it into view.
    LaunchedEffect(confirmRestore) { if (confirmRestore) scroll.animateScrollTo(scroll.maxValue) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(bottom = 32.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).quietClickable(back), contentAlignment = Alignment.Center) { BackGlyph() }
            Text((category?.title ?: "settings").uppercase(), style = TeType.title, color = TeColors.White)
        }

        when (category) {
            null -> {
                Spacer(Modifier.height(12.dp))
                SettingsRow("Colors", "Main quests, side quests, facts", into = true) { category = Category.Colors }
                SettingsRow("Quests and dates", "Where done quests go, how dates are written", into = true) { category = Category.List }
                // What needs a look shows here too, without going in.
                val look = cloud is CloudState.Trouble || cloud is CloudState.Another
                val panel by vm.backup.panel.collectAsStateWithLifecycle()
                SettingsRow(
                    "Backup", "In your Dropbox, or in a CSV file", into = true,
                    value = if (look) "look" else if (panel?.choices?.whole == true) "on" else null, color = if (look) TeColors.Signal else TeColors.Clear,
                ) { category = Category.Backup }
                Spacer(Modifier.height(24.dp))
                val context = LocalContext.current
                val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
                Text(
                    "Quests $version — part of claudio.\nType: Space Mono & Doto, SIL Open Font License.",
                    style = TeType.body,
                    color = TeColors.Dim,
                )
            }
            Category.Colors -> {
                Section("main quest color")
                ColorPicker(settings.mainColor) { vm.setColor(QuestType.MAIN, it) }
                Section("side quest color")
                ColorPicker(settings.sideColor) { vm.setColor(QuestType.SIDE, it) }
                Section("fact color")
                ColorPicker(settings.factColor) { vm.setColor(QuestType.FACT, it) }
                Spacer(Modifier.height(12.dp))
                TeButton("reset colors", { vm.resetColors() })

            }
            Category.List -> {
                Section("done quests")
                Row(
                    Modifier.fillMaxWidth().height(40.dp).quietClickable { vm.setSinkDone(!settings.sinkDone) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val on = settings.sinkDone
                    Box(
                        Modifier.size(14.dp)
                            .border(1.dp, if (on) TeColors.White else TeColors.Dim, TeShape)
                            .padding(3.dp)
                            .then(if (on) Modifier.background(TeColors.White) else Modifier),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("sink below the open ones", style = TeType.input, color = if (on) TeColors.White else TeColors.Dim, modifier = Modifier.weight(1f))
                    TeLabel(if (on) "on" else "off")
                }

                Section("date format")
                val sample = LocalDate.now()
                DateStyle.entries.forEach { style ->
                    val on = style == settings.dateStyle
                    Row(
                        Modifier.fillMaxWidth().height(40.dp).quietClickable { vm.setDateStyle(style) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(14.dp)
                                .border(1.dp, if (on) TeColors.White else TeColors.Dim, TeShape)
                                .padding(3.dp)
                                .then(if (on) Modifier.background(TeColors.White) else Modifier),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(style.label, style = TeType.input, color = if (on) TeColors.White else TeColors.Dim, modifier = Modifier.weight(1f))
                        TeLabel(style.format(sample))
                    }
                }

            }
            Category.Backup -> {
                Spacer(Modifier.height(16.dp))
                CloudStatus(cloud, vm)
                Text(
                    (if (cloud == CloudState.Off) "Quests live only on this phone, unless you turn on the cloud backup in the Claudio launcher's settings. " else "") +
                        "Export a CSV to keep a copy of your own; restoring replaces everything with the file's contents.",
                    style = TeType.body,
                    color = TeColors.Dim,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TeButton("export csv", { exporter.launch("quests-${LocalDate.now()}.csv") })
                    TeButton("restore csv", { confirmRestore = true; vm.clearBackupMessage() })
                }
                if (confirmRestore) {
                    Spacer(Modifier.height(12.dp))
                    Column(
                        Modifier.fillMaxWidth().border(1.dp, TeColors.Signal, TeShape).padding(12.dp),
                    ) {
                        Text(
                            "This replaces all $count quests on the phone with the file's quests.",
                            style = TeType.body,
                            color = TeColors.White,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TeButton(
                                "choose file",
                                { importer.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream", "*/*")) },
                                color = TeColors.Signal,
                            )
                            TeButton("cancel", { confirmRestore = false })
                        }
                    }
                }
                if (backupMessage != null) {
                    Spacer(Modifier.height(12.dp))
                    TeLabel(backupMessage, color = if (backupMessage.contains("failed")) TeColors.Signal else TeColors.White)
                }
                Spacer(Modifier.height(4.dp))
                TeLabel("$count quests stored")

            }
        }
    }
}

/** The suite's cloud backup, turned on in the launcher: what of Quests goes in, the same panel as there. */
@Composable
private fun CloudStatus(cloud: CloudState, vm: QuestsViewModel) {
    fun day(at: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(at))
    val panel by vm.backup.panel.collectAsStateWithLifecycle()
    if (cloud is CloudState.Another) {
        Column(Modifier.fillMaxWidth().border(1.dp, TeColors.Signal, TeShape).padding(12.dp)) {
            Text(
                "Your cloud backup has quests from before, last changed ${day(cloud.at)}. Bring them in next to the ones here, or go on with only these? Then the old ones stay in the backup thirty days more.",
                style = TeType.body,
                color = TeColors.White,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TeButton("bring them in", { vm.bringBack() })
                TeButton("only these", { vm.keepMine() })
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    val p = panel ?: return
    BackupPanel(
        "Quests", p.at, p.trouble.takeIf { cloud !is CloudState.Another }, p.choices.whole,
        vm.backup.parts.map { BackupLine(it.id, it.title, it.text, p.choices.wants(it.id, it.first)) },
    ) { id, on -> vm.backup.choose(id ?: Choices.WHOLE, on) }
    if (p.choices.whole && cloud !is CloudState.Another) TeButton(if (cloud == CloudState.Working) "saving" else "save now", { vm.backup.run(sure = true) })
    Section("a file of your own")
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(28.dp))
    TeLabel(title)
    Spacer(Modifier.height(4.dp))
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(TeColors.Line))
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ColorPicker(current: Long, onPick: (Long) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PresetColors.forEach { argb ->
            val on = argb == current
            Box(
                Modifier
                    .size(32.dp)
                    .border(if (on) 2.dp else 0.dp, if (on) TeColors.White else Color.Transparent, TeShape)
                    .padding(if (on) 4.dp else 0.dp)
                    .background(Color(argb), TeShape)
                    .quietClickable { onPick(argb) },
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    HexField(current, onPick)
}

@Composable
private fun HexField(current: Long, onPick: (Long) -> Unit) {
    val formatted = "#%06X".format(current and 0xFFFFFF)
    var text by remember(current) { mutableStateOf(formatted) }
    val valid = Regex("#?[0-9A-Fa-f]{6}").matches(text)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 20.dp, height = 20.dp).background(Color(current), TeShape))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = text,
            onValueChange = { v ->
                text = v.take(7).uppercase()
                if (Regex("#?[0-9A-Fa-f]{6}").matches(text)) {
                    onPick(0xFF000000 or text.removePrefix("#").toLong(16))
                }
            },
            modifier = Modifier
                .width(120.dp)
                .border(1.dp, if (valid) TeColors.Line else TeColors.Signal, TeShape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            singleLine = true,
            textStyle = TeType.input.copy(color = TeColors.White),
            cursorBrush = SolidColor(TeColors.White),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
        )
    }
}
