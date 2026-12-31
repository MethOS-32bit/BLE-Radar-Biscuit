package f.cking.software.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vanpra.composematerialdialogs.rememberMaterialDialogState
import f.cking.software.BuildConfig
import f.cking.software.R
import f.cking.software.data.biscuit.BiscuitScannerHelper
import f.cking.software.data.helpers.ScanConfig
import f.cking.software.data.helpers.ScanConfig.Companion.indexOfClosest
import f.cking.software.data.helpers.ScanPreset
import f.cking.software.dateTimeStringFormat
import f.cking.software.utils.graphic.BottomNavigationSpacer
import f.cking.software.utils.graphic.FABSpacer
import f.cking.software.utils.graphic.RoundedBox
import f.cking.software.utils.graphic.Switcher
import f.cking.software.utils.graphic.ThemedDialog
import f.cking.software.utils.graphic.agreementDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

object SettingsScreen {

    @Composable
    fun Screen() {
        val viewModel: SettingsViewModel = koinViewModel()
        Column(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            ProjectInformationBlock(viewModel = viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            BiscuitBlock(viewModel = viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            ScanSettingsBlock(viewModel = viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            BackgroundBlock(viewModel = viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            AppSettings(viewModel = viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            DatabaseBlock(viewModel = viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            LocationBlock(viewModel = viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            if (BuildConfig.DEBUG) {
                ShaderTestButton(viewModel = viewModel)
                Spacer(modifier = Modifier.height(8.dp))
            }
            AppInfo()
            SecretCatPhoto()
            FABSpacer()
        }
    }

    @Composable
    private fun LocationInfo(viewModel: SettingsViewModel) {
        Column {
            val locationData = viewModel.locationData
            if (locationData == null) {
                Text(text = stringResource(R.string.no_location_data_yet), fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = stringResource(R.string.location_fetches_only_if_service_is_turned_on), fontWeight = FontWeight.Light)
            } else {
                val formattedTime = locationData.emitTime.dateTimeStringFormat("HH:mm")
                Text(text = stringResource(R.string.last_location_update_time, formattedTime), fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = stringResource(R.string.lat_template, locationData.location.latitude), fontWeight = FontWeight.Light)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = stringResource(R.string.lng_template, locationData.location.longitude), fontWeight = FontWeight.Light)
            }
        }
    }

    @Composable
    private fun LocationBlock(viewModel: SettingsViewModel) {
        RoundedBox(internalPaddings = 0.dp) {
            Box(modifier = Modifier.padding(16.dp)) {
                LocationInfo(viewModel)
            }
            UseGpsLocationOnly(viewModel)
        }
    }

    @Composable
    private fun DatabaseBlock(viewModel: SettingsViewModel) {
        RoundedBox {
            Text(text = stringResource(R.string.database_information), fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))

            val databaseInfo = viewModel.databaseInfo
            if (databaseInfo != null) {
                Text(text = stringResource(R.string.database_size, Formatter.formatFileSize(LocalContext.current, databaseInfo.sizeBytes)))
                Text(text = stringResource(R.string.database_devices_count, databaseInfo.totalDevices.toString()))
                Text(text = stringResource(R.string.database_locations_count, databaseInfo.totalGeotags.toString()))

                Spacer(modifier = Modifier.height(12.dp))
            }
            Text(text = stringResource(R.string.database_actions), fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))
            BackupDB(viewModel = viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            RestoreDB(viewModel = viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            ClearGarbageButton(viewModel)
            Spacer(modifier = Modifier.height(8.dp))
            ClearLocationsButton(viewModel)
        }
    }

    @Composable
    private fun ClearGarbageButton(viewModel: SettingsViewModel) {
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = { viewModel.onRemoveGarbageClick() },
            enabled = !viewModel.garbageRemovingInProgress
        ) {
            Text(text = stringResource(R.string.clear_garbage), color = MaterialTheme.colorScheme.onPrimary)
        }
    }

    @Composable
    private fun RestoreDB(viewModel: SettingsViewModel) {
        val dialogState = rememberMaterialDialogState()

        ThemedDialog(
            dialogState = dialogState,
            buttons = {
                negativeButton(
                    text = stringResource(R.string.cancel),
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface)
                ) { dialogState.hide() }
                positiveButton(text = stringResource(R.string.confirm), textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface)) {
                    dialogState.hide()
                    viewModel.onRestoreDBClick()
                }
            },
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(text = stringResource(R.string.restore_data_from_file_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(text = stringResource(R.string.restore_data_from_file_subtitle))
            }
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = { dialogState.show() },
            enabled = !viewModel.backupDbInProgress
        ) {
            Text(text = stringResource(R.string.settings_restore_database), color = MaterialTheme.colorScheme.onPrimary)
        }
    }

    @Composable
    private fun BackupDB(viewModel: SettingsViewModel) {
        val dialogState = rememberMaterialDialogState()

        ThemedDialog(
            dialogState = dialogState,
            buttons = {
                negativeButton(
                    text = stringResource(R.string.cancel),
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface)
                ) { dialogState.hide() }
                positiveButton(text = stringResource(R.string.confirm), textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface)) {
                    dialogState.hide()
                    viewModel.onBackupDBClick()
                }
            },
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(text = stringResource(R.string.backup_database_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(text = stringResource(R.string.backup_database_subtitle))
            }
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = { dialogState.show() },
            enabled = !viewModel.backupDbInProgress
        ) {
            Text(text = stringResource(R.string.settings_backup_database), color = MaterialTheme.colorScheme.onPrimary)
        }
    }

    @Composable
    private fun SecretCatPhoto() {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            BottomNavigationSpacer()
            repeat(50) {
                Image(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .alpha(0.1f)
                        .width(30.dp),
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                    painter = painterResource(id = R.drawable.cat_footprint),
                    contentDescription = null
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
            Spacer(modifier = Modifier.height(16.dp))
            Column {
                Image(
                    painter = painterResource(id = R.drawable.appa),
                    contentDescription = stringResource(id = R.string.secret_cat),
                    contentScale = ContentScale.FillWidth
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = stringResource(id = R.string.secret_cat), fontWeight = FontWeight.Light)
            }
        }
    }

    @Composable
    private fun ClearLocationsButton(viewModel: SettingsViewModel) {

        val dialogState = rememberMaterialDialogState()

        ThemedDialog(
            dialogState = dialogState,
            buttons = {
                negativeButton(
                    text = stringResource(R.string.cancel),
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface)
                ) { dialogState.hide() }
                positiveButton(text = stringResource(R.string.confirm), textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface)) {
                    dialogState.hide()
                    viewModel.onClearLocationsClick()
                }
            },
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(text = stringResource(R.string.clear_all_location_history_dialog_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = { dialogState.show() },
            enabled = !viewModel.locationRemovingInProgress
        ) {
            Text(text = stringResource(R.string.settings_clear_all_location_history), color = MaterialTheme.colorScheme.onPrimary)
        }
    }

    @Composable
    private fun UseGpsLocationOnly(viewModel: SettingsViewModel) {
        Switcher(
            value = viewModel.useGpsLocationOnly,
            title = stringResource(R.string.settings_use_gps_title),
            subtitle = stringResource(R.string.settings_use_gps_subtitle),
            onClick = { viewModel.onUseGpsLocationOnlyClick() }
        )
    }

    @Composable
    private fun BackgroundBlock(viewModel: SettingsViewModel) {
        // It's changed in the system settings, so it has to be checked again when the user is back
        val isUnrestricted by produceState(initialValue = viewModel.isBatteryUsageUnrestricted()) {
            while (true) {
                value = viewModel.isBatteryUsageUnrestricted()
                delay(1_000)
            }
        }
        RoundedBox {
            val title = if (isUnrestricted) R.string.background_allowed_title else R.string.background_restricted_title
            val description = if (isUnrestricted) R.string.background_allowed_description else R.string.background_restricted_description
            Text(text = stringResource(title), fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = stringResource(description), fontWeight = FontWeight.Light)
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = { if (isUnrestricted) viewModel.onOpenAppSettingsClick() else viewModel.onAllowBackgroundClick() },
            ) {
                val button = if (isUnrestricted) R.string.background_open_settings else R.string.background_allow
                Text(text = stringResource(button), color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }

    @Composable
    private fun ScanSettingsBlock(viewModel: SettingsViewModel) {
        val config = viewModel.scanConfig
        val preset = viewModel.scanPreset
        var isExpanded by rememberSaveable { mutableStateOf(false) }

        RoundedBox(internalPaddings = 0.dp) {
            Text(modifier = Modifier.padding(16.dp), text = stringResource(R.string.scan_settings_title), fontWeight = FontWeight.SemiBold)
            ScanPreset.entries.forEach { item ->
                val (title, description) = when (item) {
                    ScanPreset.HIGH_PERFORMANCE -> R.string.scan_preset_high_performance to R.string.scan_preset_high_performance_description
                    ScanPreset.STANDARD -> R.string.scan_preset_standard to R.string.scan_preset_standard_description
                    ScanPreset.BATTERY_SAVER -> R.string.scan_preset_battery_saver to R.string.scan_preset_battery_saver_description
                }
                PresetRow(
                    isSelected = preset == item,
                    title = stringResource(title),
                    description = stringResource(description),
                    onClick = { viewModel.onScanConfigChanged(item.config) },
                )
            }
            PresetRow(
                isSelected = preset == null,
                title = stringResource(R.string.scan_preset_custom),
                description = stringResource(R.string.scan_preset_custom_description),
                onClick = { isExpanded = true },
            )
            TextButton(modifier = Modifier.padding(horizontal = 8.dp), onClick = { isExpanded = !isExpanded }) {
                Text(text = stringResource(if (isExpanded) R.string.scan_settings_hide_values else R.string.scan_settings_adjust_values))
            }
            if (isExpanded) {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ValueSlider(R.string.scan_duration, config.scanDurationSec, ScanConfig.SCAN_DURATIONS_SEC) {
                        viewModel.onScanConfigChanged(viewModel.scanConfig.copy(scanDurationSec = it))
                    }
                    ValueSlider(R.string.scan_pause_screen_on, config.pauseScreenOnSec, ScanConfig.PAUSES_SEC) {
                        viewModel.onScanConfigChanged(viewModel.scanConfig.copy(pauseScreenOnSec = it))
                    }
                    ValueSlider(R.string.scan_pause_screen_off, config.pauseScreenOffSec, ScanConfig.PAUSES_SEC) {
                        viewModel.onScanConfigChanged(viewModel.scanConfig.copy(pauseScreenOffSec = it))
                    }
                    ValueSlider(R.string.scan_location_interval, config.locationIntervalSec, ScanConfig.LOCATION_INTERVALS_SEC) {
                        viewModel.onScanConfigChanged(viewModel.scanConfig.copy(locationIntervalSec = it))
                    }
                }
                Switcher(
                    value = config.ignoreBatterySaver,
                    title = stringResource(R.string.scan_ignore_battery_saver_title),
                    subtitle = stringResource(R.string.scan_ignore_battery_saver_description),
                    onClick = { viewModel.onScanConfigChanged(config.copy(ignoreBatterySaver = !config.ignoreBatterySaver)) },
                )
                val note = if (viewModel.useBiscuit) {
                    stringResource(R.string.scan_settings_biscuit_note)
                } else {
                    stringResource(R.string.scan_settings_phone_note, ScanConfig.PHONE_MIN_CYCLE_SEC)
                }
                Text(modifier = Modifier.padding(16.dp), text = note, fontWeight = FontWeight.Light, fontSize = 12.sp)
            }
        }
    }

    @Composable
    private fun PresetRow(isSelected: Boolean, title: String, description: String, onClick: () -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = isSelected, onClick = null)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = description, fontWeight = FontWeight.Light, fontSize = 12.sp)
            }
        }
    }

    @Composable
    private fun ValueSlider(titleId: Int, value: Int, options: List<Int>, onChange: (Int) -> Unit) {
        val title = stringResource(titleId)
        val valueText = stringResource(R.string.seconds_short, value)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(modifier = Modifier.weight(1f), text = title)
            Text(text = valueText, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = valueText
            },
            value = options.indexOfClosest(value).toFloat(),
            onValueChange = { onChange(options[it.roundToInt().coerceIn(options.indices)]) },
            valueRange = 0f..options.lastIndex.toFloat(),
            steps = options.size - 2,
        )
    }

    @Composable
    private fun BiscuitBlock(viewModel: SettingsViewModel) {
        RoundedBox(internalPaddings = 0.dp) {
            Switcher(
                value = viewModel.useBiscuit,
                title = stringResource(R.string.use_biscuit_title),
                subtitle = stringResource(R.string.use_biscuit_description),
                onClick = { viewModel.onUseBiscuitClick() }
            )
            if (viewModel.useBiscuit) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val status = when (viewModel.biscuitState) {
                        BiscuitScannerHelper.State.DISCONNECTED -> R.string.biscuit_status_disconnected
                        BiscuitScannerHelper.State.SEARCHING -> R.string.biscuit_status_searching
                        BiscuitScannerHelper.State.CONNECTING -> R.string.biscuit_status_connecting
                        BiscuitScannerHelper.State.CONNECTED -> R.string.biscuit_status_connected
                    }
                    Text(text = stringResource(status), fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.onForgetBiscuitClick() }) {
                        Text(text = stringResource(R.string.forget_biscuit), color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
    }

    @Composable
    private fun AppSettings(viewModel: SettingsViewModel) {
        RoundedBox(internalPaddings = 0.dp) {
            Text(modifier = Modifier.padding(16.dp), text = stringResource(id = R.string.app_settings_title), fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Switcher(
                value = viewModel.silentModeEnabled,
                title = stringResource(R.string.silent_mode_title),
                subtitle = stringResource(id = R.string.silent_mode_subtitle),
                onClick = { viewModel.changeSilentMode() }
            )
            Switcher(
                value = viewModel.runOnStartup,
                title = stringResource(R.string.launch_on_system_startup_title),
                subtitle = null,
                onClick = { viewModel.setRunOnStartup() }
            )

            val deepAnalysisDialog = agreementDialog(
                title = stringResource(R.string.deep_analysis_warning_title),
                content = stringResource(R.string.deep_analysis_warning_text),
                agreement = stringResource(R.string.deep_analysis_agreement_text),
                buttons = { state ->
                    {
                        negativeButton(
                            stringResource(R.string.deep_analysis_decline),
                            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface)
                        ) { state.hide() }
                        positiveButton(
                            stringResource(R.string.deep_analysis_enable),
                            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface)
                        ) {
                            state.hide()
                            viewModel.onEnableDeepAnalysisClick()
                        }
                    }
                }
            )
            Switcher(
                value = viewModel.deepAnalysisEnabled,
                title = stringResource(R.string.enable_deep_analysis),
                subtitle = stringResource(R.string.enable_deep_analysis_description),
                onClick = {
                    if (viewModel.deepAnalysisEnabled) {
                        viewModel.onEnableDeepAnalysisClick()
                    } else {
                        deepAnalysisDialog.show()
                    }
                }
            )
            Switcher(
                value = viewModel.wakeUpWhileScanning,
                title = stringResource(R.string.settings_keep_screen_on_while_scanning_title),
                subtitle = stringResource(R.string.settings_keep_screen_on_while_scanning_description),
                onClick = {
                    viewModel.toggleWakeUpOnScreen()
                }
            )
        }
    }

    @Composable
    private fun ProjectInformationBlock(viewModel: SettingsViewModel) {
        RoundedBox {
            Button(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.onProjectPurposeClick() }) {
                Text(text = stringResource(R.string.button_project_purpose), color = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = stringResource(R.string.project_github_title, stringResource(id = R.string.app_name)), fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Button(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.onGithubClick() }) {
                Text(text = stringResource(R.string.open_github), color = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = stringResource(R.string.report_issue_title), fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Button(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.onReportIssueClick() }) {
                Text(text = stringResource(R.string.report), color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }

    @Composable
    private fun AppInfo() {
        RoundedBox {
            Text(text = stringResource(R.string.app_info_title), fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = stringResource(R.string.app_info_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = stringResource(if (BuildConfig.DEBUG) R.string.app_info_build_type_debug else R.string.app_info_build_type_release))
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = stringResource(R.string.app_info_distribution, BuildConfig.DISTRIBUTION))
        }
    }

    @Composable
    private fun ShaderTestButton(viewModel: SettingsViewModel) {
        RoundedBox {
            Button(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.openShadersTest() }) {
                Text(text = stringResource(R.string.shaders_test), color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}