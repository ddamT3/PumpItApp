package com.example.tandemapp.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import android.content.pm.PackageManager
import android.util.Log
import android.os.SystemClock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.example.tandemapp.data.ApplicationTracking
import com.example.tandemapp.data.ApplicationTracking.Event
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.tandemapp.data.EmbeddedTandemRepository
import com.example.tandemapp.data.ArchivedChartRepository
import com.example.tandemapp.data.ChartCacheStartup
import com.example.tandemapp.data.ChartCacheMerge
import com.example.tandemapp.data.HistoryRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.tandemapp.data.CalendarReminderRepository
import com.example.tandemapp.data.CalendarSyncResult
import com.example.tandemapp.data.LiveHistoryResult
import com.example.tandemapp.data.PumpSettingsRepository
import com.example.tandemapp.data.PumpSettingsResult
import com.example.tandemapp.data.SensorSetRepository
import com.example.tandemapp.model.PumpSettingsUiState
import com.example.tandemapp.model.SensorSetUiState
import com.example.tandemapp.viewmodel.HomeViewModel
import kotlinx.coroutines.launch
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.height
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: HomeViewModel, onExit: () -> Unit = {}) {
	val context = LocalContext.current
	val updateModel: AppUpdateViewModel = viewModel()
	var initialDataLoaded by remember { mutableStateOf(false) }
	var currentScreen by rememberSaveable { mutableStateOf(AppScreen.Login) }
	var loginError by remember { mutableStateOf<String?>(null) }
	var dashboardError by remember { mutableStateOf<String?>(null) }
	var loginBusy by remember { mutableStateOf(false) }
	var exiting by remember { mutableStateOf(false) }
	var startupFinished by remember { mutableStateOf(false) }
	var dashboardRequestBusy by remember { mutableStateOf(false) }
	var auxiliaryRequestBusy by remember { mutableStateOf(false) }
	var loginAuxiliaryCompleted by remember { mutableStateOf(false) }
	var cacheExportBusy by remember { mutableStateOf(false) }
	var cacheExportMessage by remember { mutableStateOf("") }
	var calendarExportMessage by remember { mutableStateOf<String?>(null) }
	var pumpSettingsExportMessage by remember { mutableStateOf<String?>(null) }
	var pumpSettingsState by remember { mutableStateOf<PumpSettingsUiState>(PumpSettingsUiState.Idle) }
	var sensorSetState by remember { mutableStateOf<SensorSetUiState>(SensorSetUiState.Idle) }
	var calendarReminderMessage by remember { mutableStateOf<String?>(null) }
	var homeDataStatus by remember { mutableStateOf<PageDataStatus?>(null) }
	var homeLatestData by remember { mutableStateOf<String?>(null) }
	var pumpSettingsRequestSerial by remember { mutableStateOf(0L) }

	val configuration = LocalConfiguration.current
	val adaptiveTopBarHeight =
		(configuration.screenHeightDp * GlucoseChartLayout.HomeUi.topBarHeightRatio).dp
			.coerceIn(
				GlucoseChartLayout.HomeUi.topBarMinHeight,
				GlucoseChartLayout.HomeUi.topBarMaxHeight
			)

	val prefs = remember {
		context.getSharedPreferences("login_prefs", Context.MODE_PRIVATE)
	}

	val credentialStore = remember(context) { com.example.tandemapp.data.LoginCredentialStore(context.applicationContext) }
	val savedCredentials = remember(credentialStore) { credentialStore.read() }
	var loginEmail by remember { mutableStateOf(savedCredentials?.email.orEmpty()) }
	var loginPassword by remember { mutableStateOf(savedCredentials?.password.orEmpty()) }

	var loginRememberMe by rememberSaveable {
			mutableStateOf(prefs.getBoolean("remember_me", false))
	}

	var automaticDataLoad by remember { mutableStateOf(prefs.getBoolean("automatic_data_load", false)) }

	var authenticatedPumperId by remember { mutableStateOf<String?>(null) }
	var authenticationFailed by remember { mutableStateOf(false) }
	var today by remember { mutableStateOf(LocalDate.now()) }
	LaunchedEffect(Unit) {
		while (true) {
			val now = java.time.ZonedDateTime.now()
			today = now.toLocalDate()
			val midnight = today.plusDays(1).atStartOfDay(now.zone)
			kotlinx.coroutines.delay(java.time.Duration.between(now, midnight).toMillis().coerceIn(1L, 60_000L))
		}
	}
	val apiRepo = remember(context) {
		EmbeddedTandemRepository(context.applicationContext) { email, password, result ->
			withContext(Dispatchers.Main) {
				if (email == loginEmail && password == loginPassword) {
					authenticatedPumperId = (result as? com.example.tandemapp.data.TandemAuthContextResult.Success)?.context?.pumperId
					authenticationFailed = result is com.example.tandemapp.data.TandemAuthContextResult.Failure
				}
			}
		}
	}
	val pumpSettingsRepo = remember(context, apiRepo) {
		PumpSettingsRepository(context.applicationContext, apiRepo::getAuthenticatedContext)
	}
	val sensorSetRepo = remember(context) { SensorSetRepository(context.applicationContext) }
	val calendarReminderRepo = remember(context) { CalendarReminderRepository(context.applicationContext) }
	var calendarRemindersEnabled by remember(calendarReminderRepo) {
		mutableStateOf(calendarReminderRepo.isEnabled())
	}
	val chartCacheRepo = remember(context) { ArchivedChartRepository(context.applicationContext) }
	val scope = rememberCoroutineScope()

	fun hasCalendarPermissions(): Boolean =
		ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
			ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

	fun synchronizeCalendar(data: com.example.tandemapp.model.SensorSetData) {
		if (!calendarReminderRepo.isEnabled() || !hasCalendarPermissions()) return
		calendarReminderMessage = when (val result = calendarReminderRepo.synchronize(data)) {
			CalendarSyncResult.Success -> "Calendar reminders synchronized"
			is CalendarSyncResult.Failure -> result.message
		}
	}

	val calendarPermissionLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.RequestMultiplePermissions()
	) { permissions ->
		val granted = permissions[Manifest.permission.READ_CALENDAR] == true &&
			permissions[Manifest.permission.WRITE_CALENDAR] == true
		calendarRemindersEnabled = granted
		calendarReminderRepo.setEnabled(granted)
		calendarReminderMessage = if (granted) {
			"Calendar access granted; reminders will sync after the next data update"
		} else {
			"Calendar permission is required"
		}
	}
	val sensorWarning = (sensorSetState as? SensorSetUiState.Ready)?.data?.let {
		SensorSetWarning.hasWarning(it.remainingInsulinUnits, it.estimatedSensorEnd, it.nextSetChangeDue, today)
	} ?: false
	val loginBadge = when {
		loginBusy -> null
		authenticationFailed -> Color(0xFFC62828)
		authenticatedPumperId != null -> Color(0xFF2E7D32)
		else -> null
	}
	val dashboardBadge = if (!dashboardRequestBusy && !loginBusy && homeDataStatus == PageDataStatus.Updated) PageDataStatus.Updated.color else null
	val pageDataStatus = when (currentScreen) {
		AppScreen.Home -> homeDataStatus
		AppScreen.PumpSettings -> (pumpSettingsState as? PumpSettingsUiState.Ready)?.data?.let {
			if (it.isFromCache) PageDataStatus.Cached else PageDataStatus.Updated
		}
		AppScreen.SensorSet -> (sensorSetState as? SensorSetUiState.Ready)?.data?.let {
			if (it.isFromCache) PageDataStatus.Cached else PageDataStatus.Updated
		}
		else -> null
	}

	LaunchedEffect(currentScreen) {
		ApplicationTracking.record(when (currentScreen) {
			AppScreen.Login -> Event.SCREEN_LOGIN
			AppScreen.Home -> Event.SCREEN_HOME
			else -> Event.SCREEN_OTHER
		})
	}

	LaunchedEffect(currentScreen, pageDataStatus) {
		Log.i("TandemStartupPerf", "ui status observed screen=$currentScreen status=$pageDataStatus elapsedRealtimeMs=${SystemClock.elapsedRealtime()}")
	}


	suspend fun loadPumpSettings() {
		val requestSerial = ++pumpSettingsRequestSerial
		if (loginEmail.isBlank() || loginPassword.isBlank()) {
			if (requestSerial == pumpSettingsRequestSerial) {
				pumpSettingsState = PumpSettingsUiState.Error("Missing credentials")
			}
			return
		}
		pumpSettingsState = PumpSettingsUiState.Loading
		val loadedState = when (val result = pumpSettingsRepo.loadCurrent(loginEmail, loginPassword)) {
			is PumpSettingsResult.Success -> PumpSettingsUiState.Ready(result.data)
			is PumpSettingsResult.Failure -> PumpSettingsUiState.Error(result.message)
		}
		if (requestSerial == pumpSettingsRequestSerial) pumpSettingsState = loadedState
	}

	suspend fun loadSensorSet(loadSettings: Boolean = true) {
		val email = loginEmail
		val password = loginPassword
		val initialAccount = authenticatedPumperId
		val cached = initialAccount?.let { sensorSetRepo.readCached(it) }
		if (cached != null) sensorSetState = SensorSetUiState.Ready(cached)
		else sensorSetState = SensorSetUiState.Loading
		if (loginEmail.isBlank() || loginPassword.isBlank()) {
			if (cached == null) sensorSetState = SensorSetUiState.Error("Missing credentials")
			return
		}

		val eventsResult = apiRepo.loadArchivedHistory(email, password, HistoryRequest.create(LocalDate.now(), auxiliary = true), chartCacheRepo) {}
		val account = authenticatedPumperId
		if (email != loginEmail || password != loginPassword || account == null || (initialAccount != null && initialAccount != account)) {
			pumpSettingsState = PumpSettingsUiState.Idle
			sensorSetState = SensorSetUiState.Error("Unable to verify sensor and infusion set account")
			return
		}
		val settingsData = if (loadSettings) {
			pumpSettingsState = PumpSettingsUiState.Loading
			when (val settingsResult = pumpSettingsRepo.loadCurrent(email, password)) {
				is PumpSettingsResult.Success -> {
					pumpSettingsState = PumpSettingsUiState.Ready(settingsResult.data)
					settingsResult.data
				}
				is PumpSettingsResult.Failure -> {
					pumpSettingsState = PumpSettingsUiState.Error(settingsResult.message)
					null
				}
			}
		} else {
			(pumpSettingsState as? PumpSettingsUiState.Ready)?.data
		}
		if (email != loginEmail || password != loginPassword || authenticatedPumperId != account) {
			sensorSetState = SensorSetUiState.Error("Unable to verify sensor and infusion set account")
			pumpSettingsState = PumpSettingsUiState.Idle
			return
		}
		if (eventsResult is LiveHistoryResult.Success) {
			val updated = sensorSetRepo.update(eventsResult.dataset, settingsData, account)
			if (updated != null) synchronizeCalendar(updated)
			sensorSetState = updated?.let { SensorSetUiState.Ready(it) }
				?: cached?.let { SensorSetUiState.Ready(it) }
				?: SensorSetUiState.Error("No sensor or infusion set data available")
		} else if (cached == null) {
			sensorSetState = SensorSetUiState.Error("Unable to load sensor and infusion set data")
		}
	}

	// Keep secondary failures separate from the already published Dashboard.
	suspend fun loadLoginAuxiliary() {
		try {
			loadSensorSet()
		} catch (cancelled: kotlinx.coroutines.CancellationException) {
			throw cancelled
		} catch (_: Exception) {
			if (sensorSetState !is SensorSetUiState.Ready) sensorSetState = SensorSetUiState.Error("Unable to load sensor and infusion set data")
			if (pumpSettingsState !is PumpSettingsUiState.Ready) pumpSettingsState = PumpSettingsUiState.Error("Unable to load pump settings")
		}
	}

	fun launchAuxiliaryRequest(block: suspend () -> Unit) {
		if (!startupFinished || loginBusy || dashboardRequestBusy || auxiliaryRequestBusy || exiting) return
		auxiliaryRequestBusy = true
		scope.launch {
			try { block() }
			finally { auxiliaryRequestBusy = false }
		}
	}

	suspend fun loadDashboardHistory(username: String, password: String, selectedDate: LocalDate, operation: Long = ApplicationTracking.nextOperation()): LiveHistoryResult =
		apiRepo.loadArchivedHistory(username, password, HistoryRequest.create(selectedDate), chartCacheRepo, operation) { state ->
			withContext(Dispatchers.Main) { vm.setLiveDataOffMain(state, selectedDate) }
		}

	// Claim synchronously on Main before launch. A second UI action must not queue
	// behind the first request with an obsolete date or credentials.
	fun launchDashboardRequest(block: suspend () -> Unit) {
		if (!startupFinished || loginBusy || exiting || dashboardRequestBusy || auxiliaryRequestBusy) return
		dashboardRequestBusy = true
		scope.launch {
			try { block() }
			finally { dashboardRequestBusy = false }
		}
	}


	LaunchedEffect(Unit) {
		val operation = ApplicationTracking.nextOperation()
		try {
			if (!loginRememberMe || loginEmail.isBlank() || loginPassword.isBlank()) return@LaunchedEffect
			val email = loginEmail
			val password = loginPassword
			val downloadAtStartup = automaticDataLoad
			val today = LocalDate.now()
			ApplicationTracking.record(Event.STARTUP_AUTH_START, operation)
			val authenticated = apiRepo.getAuthenticatedContext(email, password)
			val auth = (authenticated as? com.example.tandemapp.data.TandemAuthContextResult.Success)?.context
			if (auth == null) {
				ApplicationTracking.record(Event.STARTUP_AUTH_FAILURE, operation)
				loginError = "Tandem authentication required. Cached data not available."
				return@LaunchedEffect
			}
			ApplicationTracking.record(Event.STARTUP_AUTH_SUCCESS, operation)
			val cachedChart = try {
				chartCacheRepo.read { result ->
					val snapshot = (result as? ChartCacheStartup.Result.Ready)?.snapshot
					if (snapshot == null || !com.example.tandemapp.data.CacheAccountBinding.matches(snapshot.manifest, auth.pumperId)) {
						false
					} else {
						withContext(Dispatchers.Main) {
							vm.setLiveDataOffMain(ChartCacheMerge.fromSnapshot(snapshot), today)
							homeLatestData = snapshot.latestTimestamp
						}
						true
					}
				}
			} catch (cancelled: kotlinx.coroutines.CancellationException) {
				throw cancelled
			} catch (_: Exception) { false }
			if (cachedChart) {
				homeDataStatus = PageDataStatus.Cached
				vm.jumpToLatest()
				ApplicationTracking.record(Event.STARTUP_CACHED_READY, operation)
				initialDataLoaded = true
				if (currentScreen == AppScreen.Login) currentScreen = AppScreen.Home
			} else {
				ApplicationTracking.record(Event.STARTUP_CACHE_UNAVAILABLE, operation)
				loginError = "No authorized cached data. Sign in to load data."
			}
			if (!downloadAtStartup) {
				// No extra Tandem requests when automatic data loading is disabled.
				sensorSetRepo.readCached(auth.pumperId)?.let { sensorSetState = SensorSetUiState.Ready(it) }
				loginAuxiliaryCompleted = cachedChart
				return@LaunchedEffect
			}
			val result = loadDashboardHistory(email, password, today, operation)
			if (result is LiveHistoryResult.Success) {
				if (result.publishedCurrent) homeLatestData = result.latestTimestamp
				loginError = AUTH_SUCCESS_MESSAGE
				vm.selectAnchorDate(today)
				homeDataStatus = if (result.publishedCurrent) PageDataStatus.Updated else PageDataStatus.Historical
				ApplicationTracking.record(Event.STARTUP_UPDATED_READY, operation)
				vm.jumpToLatest()
				initialDataLoaded = true
				if (currentScreen == AppScreen.Login) currentScreen = AppScreen.Home
				loadLoginAuxiliary()
				loginAuxiliaryCompleted = true
			} else {
				loginError = if (cachedChart) "Update failed. Cached data retained." else "Unable to load data."
			}
		} catch (cancelled: kotlinx.coroutines.CancellationException) {
			throw cancelled
		} catch (error: Exception) {
			ApplicationTracking.record(ApplicationTracking.failureCategory(error), operation)
			loginError = "Unable to complete startup."
		} finally { startupFinished = true }
	}

	LaunchedEffect(startupFinished, initialDataLoaded, loginAuxiliaryCompleted, loginBusy, auxiliaryRequestBusy, dashboardRequestBusy, updateModel.automaticEnabled) {
		if (canCheckAutomaticVersion(startupFinished, initialDataLoaded, loginAuxiliaryCompleted,
			loginBusy || auxiliaryRequestBusy || dashboardRequestBusy, updateModel.automaticEnabled)) updateModel.checkAutomatically()
	}

	dashboardError?.let { message ->
		AlertDialog(
			onDismissRequest = { dashboardError = null },
			title = { Text("Data request failed") },
			text = { Text("$message\nPrevious dashboard data retained.") },
			confirmButton = { TextButton(onClick = { dashboardError = null }) { Text("OK") } }
		)
	}

	var exitBlocked by remember { mutableStateOf(false) }
	fun requestExit() {
		if (exiting) return
		val operation = ApplicationTracking.nextOperation()
		ApplicationTracking.record(Event.EXIT_REQUEST, operation)
		if (!startupFinished || loginBusy || dashboardRequestBusy || cacheExportBusy ||
			updateModel.state.busy || scope.coroutineContext[kotlinx.coroutines.Job]?.children?.any { it.isActive } == true) {
			ApplicationTracking.record(Event.EXIT_WAIT, operation)
			exitBlocked = true
		} else {
			exiting = true
			ApplicationTracking.record(Event.EXIT_COMPLETE, operation)
			onExit()
		}
	}
	BackHandler(enabled = currentScreen != AppScreen.Monitor) { requestExit() }
	if (exitBlocked) {
		AlertDialog(
			onDismissRequest = { exitBlocked = false },
			title = { Text("Operation in progress") },
			text = { Text("Retry Exit when completed.") },
			confirmButton = { TextButton(onClick = { exitBlocked = false }) { Text("OK") } }
		)
	}

	Scaffold(
		topBar = {
			Box(
				modifier = Modifier
					.fillMaxWidth()
					.height(adaptiveTopBarHeight)
					.padding(horizontal = GlucoseChartLayout.HomeUi.adaptiveHorizontalPadding(configuration.screenWidthDp.dp)),
				contentAlignment = Alignment.BottomStart
			) {
				Row(
					modifier = Modifier.fillMaxWidth().padding(
						bottom = GlucoseChartLayout.HomeUi.topBarTitleBottomPadding
					),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically
				) {
					Text(
						text = currentScreen.title,
						style = MaterialTheme.typography.titleLarge,
						fontWeight = FontWeight.Bold,
						fontSize = GlucoseChartLayout.HomeUi.topBarTitleFontSize
					)
					pageDataStatus?.let { status ->
						val showUpload = currentScreen == AppScreen.Home && status != PageDataStatus.Historical
						Column(horizontalAlignment = Alignment.End) {
							Text(
								text = status.label,
								color = status.color,
								fontSize = 16.sp,
								lineHeight = if (showUpload) 18.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
								fontWeight = FontWeight.Normal,
								maxLines = 1,
								softWrap = false
							)
							if (showUpload) {
								Text(
									text = "Last data: " + formatDashboardLastData(homeLatestData),
									style = MaterialTheme.typography.labelSmall,
									fontSize = 10.sp,
									lineHeight = 12.sp,
									maxLines = 1,
									softWrap = false
								)
							}
						}
					}
				}
			}
		},
		bottomBar = {
			if (currentScreen != AppScreen.Monitor) Surface(color = NavigationBarDefaults.containerColor) {
				NavigationBar(
					modifier = Modifier.windowInsetsPadding(NavigationBarDefaults.windowInsets).height(64.dp),
					windowInsets = WindowInsets(0, 0, 0, 0)
				) {
				NavigationBarItem(
					selected = currentScreen == AppScreen.Login,
					enabled = !loginBusy && !auxiliaryRequestBusy && !dashboardRequestBusy && !exiting,
					onClick = { currentScreen = AppScreen.Login },
					icon = {
						NavigationStatusIcon(loginBadge) {
							Icon(imageVector = Icons.Outlined.Lock, contentDescription = "Login", modifier = Modifier.size(21.dp))
						}
					},
					label = { Text("Login", fontSize = 10.sp) }
				)

				NavigationBarItem(
					selected = currentScreen == AppScreen.Home,
					enabled = (startupFinished || homeDataStatus == PageDataStatus.Cached) && !loginBusy && !exiting,
					onClick = { currentScreen = AppScreen.Home },
					icon = { NavigationStatusIcon(dashboardBadge) { DashboardChartIcon() } },
					label = { Text("Dashboard", fontSize = 10.sp) }
				)

				NavigationBarItem(
					selected = currentScreen == AppScreen.Calendar,
					enabled = startupFinished && !loginBusy && !dashboardRequestBusy && !auxiliaryRequestBusy && !exiting,
					onClick = { currentScreen = AppScreen.Calendar },
					icon = { CalendarMonthGridIcon() },
					label = { Text("Calendar", fontSize = 10.sp) }
				)

				NavigationBarItem(
					selected = currentScreen == AppScreen.PumpSettings,
					enabled = startupFinished && !loginBusy && !dashboardRequestBusy && !auxiliaryRequestBusy && !exiting,
					onClick = {
						currentScreen = AppScreen.PumpSettings
						val settingsCached = (pumpSettingsState as? PumpSettingsUiState.Ready)?.data?.isFromCache
						if (needsAuxiliaryNavigationRefresh(settingsCached, pumpSettingsState is PumpSettingsUiState.Loading)) {
							launchAuxiliaryRequest { loadSensorSet() }
						}
					},
					icon = { PumpIcon() },
					label = { Text("Pump", fontSize = 10.sp) }
				)

				NavigationBarItem(
					selected = currentScreen == AppScreen.SensorSet,
					enabled = startupFinished && !loginBusy && !dashboardRequestBusy && !auxiliaryRequestBusy && !exiting,
					onClick = {
						currentScreen = AppScreen.SensorSet
						val sensorCached = (sensorSetState as? SensorSetUiState.Ready)?.data?.isFromCache
						if (needsAuxiliaryNavigationRefresh(sensorCached, sensorSetState is SensorSetUiState.Loading)) {
							launchAuxiliaryRequest { loadSensorSet() }
						}
					},
					icon = { NavigationStatusIcon(if (sensorWarning) Color(0xFFC62828) else null) { SensorSetIcon() } },
					label = { Text("Sensor Set", fontSize = 10.sp) }
				)

				}
			}
		}
	) { innerPadding ->
		when (currentScreen) {
			AppScreen.Home -> HomeScreen(
				vm = vm,
				modifier = Modifier.padding(innerPadding),
				updateEnabled = startupFinished && !dashboardRequestBusy && !loginBusy && !auxiliaryRequestBusy && !exiting,
				onUpdateClick = {
					launchDashboardRequest {
						val email = loginEmail
						val password = loginPassword

						if (email.isBlank() || password.isBlank()) {
							loginError = "Credenziali mancanti"
							currentScreen = AppScreen.Login
							return@launchDashboardRequest
						}

						Log.d("CalendarDebug", "home update live dataset for ${vm.state.value.anchorDate}")

				val result = loadDashboardHistory(
							username = email,
							password = password,
							selectedDate = vm.state.value.anchorDate
						)

				if (result is LiveHistoryResult.Success) {
					if (result.publishedCurrent) homeLatestData = result.latestTimestamp
					loginError = AUTH_SUCCESS_MESSAGE
					if (result.publishedCurrent) {
						homeDataStatus = PageDataStatus.Updated
						Log.i("TandemStartupPerf", "home status assigned status=Updated elapsedRealtimeMs=${SystemClock.elapsedRealtime()}")
						authenticatedPumperId?.let { sensorSetRepo.update(result.dataset, null, it) }?.let { updated ->
							sensorSetState = SensorSetUiState.Ready(updated)
							synchronizeCalendar(updated)
						}
					} else {
						homeDataStatus = PageDataStatus.Historical
						Log.i("TandemStartupPerf", "home status assigned status=Historical elapsedRealtimeMs=${SystemClock.elapsedRealtime()}")
					}
				} else {
					loginError = when (result) {
						is LiveHistoryResult.AuthenticationFailure -> "Autenticazione Tandem non riuscita"
						is LiveHistoryResult.DataFailure -> "Autenticazione riuscita, aggiornamento dati fallito"
						is LiveHistoryResult.Success -> null
					}
					dashboardError = loginError
						}
					}
				}
			)

			AppScreen.Calendar -> CalendarScreen(
				vm = vm,
				availableDateColor = homeDataStatus?.color ?: PageDataStatus.Updated.color,
				onApply = { selectedDate ->
					launchDashboardRequest {
						val email = loginEmail
						val password = loginPassword


						if (email.isBlank() || password.isBlank()) {
							loginError = "Credenziali mancanti"
							currentScreen = AppScreen.Login
							return@launchDashboardRequest
						}

						Log.d("CalendarDebug", "loading live dataset for $selectedDate")

						val result = loadDashboardHistory(
							username = email,
							password = password,
							selectedDate = selectedDate
						)

						if (result is LiveHistoryResult.Success) {
							if (result.publishedCurrent) homeLatestData = result.latestTimestamp
							loginError = AUTH_SUCCESS_MESSAGE
							if (result.publishedCurrent) {
								homeDataStatus = PageDataStatus.Updated
								Log.i("TandemStartupPerf", "home status assigned status=Updated elapsedRealtimeMs=${SystemClock.elapsedRealtime()}")
								authenticatedPumperId?.let { sensorSetRepo.update(result.dataset, null, it) }?.let { updated ->
									sensorSetState = SensorSetUiState.Ready(updated)
									synchronizeCalendar(updated)
								}
							} else {
								homeDataStatus = PageDataStatus.Historical
								Log.i("TandemStartupPerf", "home status assigned status=Historical elapsedRealtimeMs=${SystemClock.elapsedRealtime()}")
							}
							currentScreen = AppScreen.Home
						} else {
							loginError = when (result) {
								is LiveHistoryResult.AuthenticationFailure -> "Autenticazione Tandem non riuscita"
								is LiveHistoryResult.DataFailure -> "Autenticazione riuscita, caricamento dati per $selectedDate fallito"
								is LiveHistoryResult.Success -> null
							}
							dashboardError = loginError
							currentScreen = AppScreen.Home
						}
					}
				},
				modifier = Modifier.padding(innerPadding),
				exportMessage = calendarExportMessage,
				onExportPumpEventsJson = {
					scope.launch {
						val email = loginEmail
						val password = loginPassword

						if (email.isBlank() || password.isBlank()) {
							calendarExportMessage = "Missing credentials"
							currentScreen = AppScreen.Login
							return@launch
						}

						val selectedDate = vm.state.value.anchorDate
						calendarExportMessage = "Downloading events JSON..."
						calendarExportMessage = apiRepo.exportPumpEventsJson(email, password, selectedDate)
					}
				}
			)

			AppScreen.PumpSettings -> PumpSettingsScreen(
				state = pumpSettingsState,
				modifier = Modifier.padding(innerPadding),
				batteryPercent = (sensorSetState as? SensorSetUiState.Ready)?.data?.batteryPercent,
				batteryTimestamp = (sensorSetState as? SensorSetUiState.Ready)?.data?.batteryTimestamp,
				onRetry = {
					launchAuxiliaryRequest {
						loadPumpSettings()
						loadSensorSet(loadSettings = false)
					}
				},
				pumpSettingsExportMessage = pumpSettingsExportMessage,
				onDownloadPumpSettingsJson = {
					scope.launch {
						if (loginEmail.isBlank() || loginPassword.isBlank()) {
							pumpSettingsExportMessage = "Missing credentials"
							currentScreen = AppScreen.Login
							return@launch
						}
						pumpSettingsExportMessage = "Downloading settings JSON..."
						pumpSettingsExportMessage = apiRepo.exportPumpSettingsJson(loginEmail, loginPassword)
					}
				}
			)

			AppScreen.SensorSet -> SensorSetScreen(
				state = sensorSetState,
				today = today,
				calendarRemindersEnabled = calendarRemindersEnabled,
				calendarMessage = calendarReminderMessage,
				onCalendarRemindersChanged = { enabled ->
					if (enabled) {
						if (hasCalendarPermissions()) {
							calendarRemindersEnabled = true
							calendarReminderRepo.setEnabled(true)
							calendarReminderMessage = "Reminders will sync after the next data update"
						} else {
							calendarPermissionLauncher.launch(
								arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
							)
						}
					} else {
						calendarRemindersEnabled = false
						calendarReminderRepo.setEnabled(false)
						calendarReminderMessage = when (val result = calendarReminderRepo.deleteManagedEvents()) {
							CalendarSyncResult.Success -> "Calendar reminders removed"
							is CalendarSyncResult.Failure -> result.message
						}
					}
				},
				modifier = Modifier.padding(innerPadding)
			)

			AppScreen.Monitor -> MemoryDiagnosticsScreen(
				onBack = { currentScreen = AppScreen.Login },
				onSystemExit = ::requestExit,
				cacheExportEnabled = authenticatedPumperId != null && startupFinished && !dashboardRequestBusy && !loginBusy && !auxiliaryRequestBusy,
				cacheExportBusy = cacheExportBusy,
				cacheExportMessage = cacheExportMessage,
				onExportCache = export@{
					val pumperId = authenticatedPumperId ?: return@export
					if (cacheExportBusy || !startupFinished || dashboardRequestBusy || loginBusy || auxiliaryRequestBusy) return@export
					cacheExportBusy = true
					cacheExportMessage = ""
					scope.launch {
						try {
							cacheExportMessage = chartCacheRepo.exportCurrent(pumperId)
						} catch (e: kotlinx.coroutines.CancellationException) {
							throw e
						} catch (_: Exception) {
							cacheExportMessage = "Current cache export failed"
						} finally {
							cacheExportBusy = false
						}
					}
				},
				modifier = Modifier.padding(innerPadding)
			)

			AppScreen.Login -> LoginScreen(
				modifier = Modifier.padding(innerPadding),
				updateModel = updateModel,
				email = loginEmail,
				password = loginPassword,
				rememberMe = loginRememberMe,
				automaticDataLoad = automaticDataLoad,
				onAutomaticDataLoadChange = { enabled ->
					automaticDataLoad = enabled
					prefs.edit().putBoolean("automatic_data_load", enabled).apply()
				},
				errorMessage = loginError,
				busy = loginBusy || !startupFinished || dashboardRequestBusy || auxiliaryRequestBusy,
				exitEnabled = !exiting && startupFinished && !loginBusy && !dashboardRequestBusy && !updateModel.state.busy,
				onAdvancedDebug = { if (startupFinished && !loginBusy && !dashboardRequestBusy && !auxiliaryRequestBusy) currentScreen = AppScreen.Monitor },
				onExit = ::requestExit,
				messageIsSuccess = loginError == AUTH_SUCCESS_MESSAGE,
				onEmailChange = { newEmail ->
					if (loginEmail != newEmail) {
						authenticatedPumperId = null
						authenticationFailed = false
						sensorSetState = SensorSetUiState.Idle
					}
					loginEmail = newEmail
					pumpSettingsState = PumpSettingsUiState.Idle
				},
				onPasswordChange = { newPassword ->
					if (loginPassword != newPassword) {
						authenticatedPumperId = null
						authenticationFailed = false
						sensorSetState = SensorSetUiState.Idle
					}
					loginPassword = newPassword
					pumpSettingsState = PumpSettingsUiState.Idle
				},
				onRememberMeChange = { checked ->
					loginRememberMe = checked
					val stored = if (checked) credentialStore.save(loginEmail, loginPassword) else credentialStore.clear()
					if (!stored) {
						loginError = "Unable to update saved credentials"
						loginRememberMe = prefs.getBoolean("remember_me", false)
					}
				},
				onSignInClick = signIn@{ email, password, rememberMe ->
					if (!startupFinished || loginBusy || dashboardRequestBusy || auxiliaryRequestBusy || exiting) return@signIn
					val operation = ApplicationTracking.nextOperation()
					ApplicationTracking.record(Event.LOGIN_CLICK, operation)
					loginBusy = true
					initialDataLoaded = false
					loginAuxiliaryCompleted = false
					sensorSetState = SensorSetUiState.Idle
					pumpSettingsState = PumpSettingsUiState.Idle
					loginError = null

					val stored = if (rememberMe) credentialStore.save(email, password) else credentialStore.clear()
					if (!stored) {
						loginError = "Unable to update saved credentials"
						loginBusy = false
						return@signIn
					}

					scope.launch {
						ApplicationTracking.record(Event.LOGIN_COROUTINE_START, operation)
						try {
						val result = loadDashboardHistory(
							username = email,
							password = password,
							selectedDate = vm.state.value.anchorDate,
							operation = operation
						)

						if (result is LiveHistoryResult.Success) {
							if (result.publishedCurrent) homeLatestData = result.latestTimestamp
							loginError = AUTH_SUCCESS_MESSAGE
							if (result.publishedCurrent) {
								homeDataStatus = PageDataStatus.Updated
								Log.i("TandemStartupPerf", "home status assigned status=Updated elapsedRealtimeMs=${SystemClock.elapsedRealtime()}")
							} else {
								homeDataStatus = PageDataStatus.Historical
								Log.i("TandemStartupPerf", "home status assigned status=Historical elapsedRealtimeMs=${SystemClock.elapsedRealtime()}")
							}
							initialDataLoaded = true
							currentScreen = AppScreen.Home
							ApplicationTracking.record(Event.LOGIN_SUCCESS, operation)
							loadLoginAuxiliary()
							loginAuxiliaryCompleted = true
						} else {
							ApplicationTracking.record(if (result is LiveHistoryResult.AuthenticationFailure) Event.LOGIN_AUTH_FAILURE else Event.LOGIN_DATA_FAILURE, operation)
							loginError = when (result) {
								is LiveHistoryResult.AuthenticationFailure -> "Autenticazione Tandem non riuscita"
								is LiveHistoryResult.DataFailure -> "Autenticazione riuscita, caricamento dati non riuscito"
								is LiveHistoryResult.Success -> null
							}
						}
						} catch (e: kotlinx.coroutines.CancellationException) {
							ApplicationTracking.record(Event.LOGIN_CANCELLED, operation)
							throw e
						} catch (_: Exception) {
							ApplicationTracking.record(Event.LOGIN_EXCEPTION, operation)
							loginError = "Unable to load dashboard"
						} finally {
							loginBusy = false
						}
					}
				}
			)
		}
	}
}

// null means Idle/Error (unless already Loading); false means current in-memory data.
internal fun needsAuxiliaryNavigationRefresh(isFromCache: Boolean?, loading: Boolean): Boolean =
	!loading && isFromCache != false

internal fun canCheckAutomaticVersion(startupFinished: Boolean, dashboardLoaded: Boolean,
	auxiliaryCompleted: Boolean, dataBusy: Boolean, enabled: Boolean): Boolean =
	startupFinished && dashboardLoaded && auxiliaryCompleted && !dataBusy && enabled

internal fun formatDashboardLastData(value: String?): String =
	value?.let { timestamp ->
		runCatching {
			// Dataset times preserve the pump's displayed wall clock, including synthetic Z.
			val local = runCatching { java.time.OffsetDateTime.parse(timestamp).toLocalDateTime() }
				.getOrElse { java.time.LocalDateTime.parse(timestamp) }
			local.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", java.util.Locale.ROOT))
		}.getOrNull()
	} ?: "N/A"

@Composable
private fun NavigationStatusIcon(color: Color?, content: @Composable () -> Unit) {
	BadgedBox(badge = { if (color != null) Badge(containerColor = color, modifier = Modifier.size(8.dp)) }) {
		content()
	}
}

private enum class PageDataStatus(val label: String, val color: Color) {
	Cached("Data Cached", Color(0xFFC62828)),
	Updated("Data Updated", Color(0xFF2E7D32)),
	Historical("Historical", Color(0xFFEF6C00))
}

private const val AUTH_SUCCESS_MESSAGE = "Authentication succeeded, data available"

private fun isNetworkAvailable(context: Context): Boolean {
	val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
		?: return false
	val network = manager.activeNetwork ?: return false
	val capabilities = manager.getNetworkCapabilities(network) ?: return false
	return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
		capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@Composable
private fun DashboardChartIcon(
	modifier: Modifier = Modifier,
	tint: Color = Color(0xFF37474F)
) {
	Canvas(modifier = modifier.size(22.dp)) {
		val w = size.width
		val h = size.height

		val stroke = w * 0.075f
		val left = w * 0.14f
		val bottom = h * 0.78f
		val top = h * 0.18f

		// assi mini dashboard
		drawLine(
			color = tint,
			start = Offset(left, top),
			end = Offset(left, bottom),
			strokeWidth = stroke
		)
		drawLine(
			color = tint,
			start = Offset(left, bottom),
			end = Offset(w * 0.86f, bottom),
			strokeWidth = stroke
		)

		// linea glicemia / trend
		val p1 = Offset(w * 0.22f, h * 0.62f)
		val p2 = Offset(w * 0.38f, h * 0.46f)
		val p3 = Offset(w * 0.55f, h * 0.56f)
		val p4 = Offset(w * 0.76f, h * 0.30f)
		drawLine(tint, p1, p2, strokeWidth = stroke)
		drawLine(tint, p2, p3, strokeWidth = stroke)
		drawLine(tint, p3, p4, strokeWidth = stroke)

		// marker evento
		drawCircle(
			color = tint,
			radius = w * 0.07f,
			center = p4
		)
	}
}

@Composable
private fun SensorSetIcon(modifier: Modifier = Modifier) {
	val tint = LocalContentColor.current
	Canvas(modifier = modifier.size(24.dp)) {
		val stroke = size.minDimension * 0.075f

		// Rounded CGM sensor.
		drawOval(
			color = tint,
			topLeft = Offset(size.width * 0.03f, size.height * 0.27f),
			size = Size(size.width * 0.38f, size.height * 0.46f),
			style = Stroke(width = stroke)
		)
		drawCircle(
			color = tint,
			radius = size.minDimension * 0.045f,
			center = Offset(size.width * 0.22f, size.height * 0.55f)
		)

		// Infusion-set symbol from the chart legend.
		val setCenter = Offset(size.width * 0.76f, size.height * 0.55f)
		val setRadius = size.minDimension * 0.21f
		drawCircle(color = tint, radius = setRadius, center = setCenter, style = Stroke(width = stroke))
		drawLine(
			color = tint,
			start = Offset(setCenter.x - setRadius, setCenter.y),
			end = Offset(setCenter.x, setCenter.y),
			strokeWidth = stroke
		)
		val sector = Path().apply {
			moveTo(setCenter.x, setCenter.y - setRadius * 0.66f)
			quadraticBezierTo(
				setCenter.x + setRadius * 0.92f,
				setCenter.y,
				setCenter.x,
				setCenter.y + setRadius * 0.66f
			)
			quadraticBezierTo(
				setCenter.x + setRadius * 0.30f,
				setCenter.y,
				setCenter.x,
				setCenter.y - setRadius * 0.66f
			)
			close()
		}
		drawPath(sector, color = tint)
	}
}

@Composable
private fun CalendarMonthGridIcon(
	modifier: Modifier = Modifier,
	tint: Color = Color(0xFF37474F)
) {
	Canvas(modifier = modifier.size(22.dp)) {
		val w = size.width
		val h = size.height

		val left = w * 0.14f
		val top = h * 0.16f
		val width = w * 0.72f
		val height = h * 0.70f

		drawRoundRect(
			color = tint,
			topLeft = Offset(left, top),
			size = Size(width, height),
			cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
		)

		drawRoundRect(
			color = Color.White,
			topLeft = Offset(left + w * 0.06f, top + h * 0.18f),
			size = Size(width - w * 0.12f, height - h * 0.26f),
			cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
		)

		drawRect(
			color = tint,
			topLeft = Offset(left + w * 0.06f, top + h * 0.22f),
			size = Size(width - w * 0.12f, h * 0.06f)
		)

		val cell = w * 0.10f
		val startX = left + w * 0.12f
		val startY = top + h * 0.36f
		val gap = w * 0.05f

		for (row in 0..1) {
			for (col in 0..2) {
				drawRoundRect(
					color = tint,
					topLeft = Offset(
						startX + col * (cell + gap),
						startY + row * (cell + gap)
					),
					size = Size(cell, cell),
					cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
				)
			}
		}

		drawRoundRect(
			color = Color.White,
			topLeft = Offset(left + w * 0.14f, top - h * 0.01f),
			size = Size(w * 0.08f, h * 0.10f),
			cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
		)
		drawRoundRect(
			color = Color.White,
			topLeft = Offset(left + width - w * 0.22f, top - h * 0.01f),
			size = Size(w * 0.08f, h * 0.10f),
			cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
		)
	}
}
