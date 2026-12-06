package com.example.tandemapp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.ui.res.painterResource
import com.example.tandemapp.st.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
internal fun LoginScreen(
	modifier: Modifier = Modifier,
	email: String,
	password: String,
	rememberMe: Boolean,
	automaticDataLoad: Boolean = false,
	onAutomaticDataLoadChange: (Boolean) -> Unit = {},
	updateModel: AppUpdateViewModel,
	errorMessage: String? = null,
	messageIsSuccess: Boolean = false,
	busy: Boolean = false,
	onExit: () -> Unit = {},
	onAdvancedDebug: () -> Unit = {},
	exitEnabled: Boolean = true,
	onEmailChange: (String) -> Unit,
	onPasswordChange: (String) -> Unit,
	onRememberMeChange: (Boolean) -> Unit,
	onSignInClick: (email: String, password: String, rememberMe: Boolean) -> Unit = { _, _, _ -> }
) {
	var passwordVisible by remember { mutableStateOf(false) }
	val uriHandler = LocalUriHandler.current
	var supportDialog by remember { mutableStateOf<String?>(null) }
	var linkError by remember { mutableStateOf(false) }
	fun openPublicLink(path: String) {
		supportDialog = null
		try {
			uriHandler.openUri("https://github.com/ddamT3/PumpItApp/$path")
		} catch (_: Exception) {
			linkError = true
		}
	}
	when (supportDialog) {
		"guide" -> AlertDialog(
			onDismissRequest = { supportDialog = null },
			title = { Text("User Guide") },
			text = {
				Column(Modifier.fillMaxWidth()) {
					OutlinedButton(onClick = { openPublicLink("blob/main/docs/user_guide_it.md") }, modifier = Modifier.fillMaxWidth()) { Text("Italiano") }
					OutlinedButton(onClick = { openPublicLink("blob/main/docs/user_guide_en.md") }, modifier = Modifier.fillMaxWidth()) { Text("English") }
				}
			},
			confirmButton = { TextButton(onClick = { supportDialog = null }) { Text("Cancel") } }
		)
		"issue" -> AlertDialog(
			onDismissRequest = { supportDialog = null },
			title = { Text("Report Issue") },
			text = { Text("GitHub issues are public and require a GitHub account. Do not share credentials, health data, account identifiers, cache files, unreviewed logs or personal screenshots.") },
			confirmButton = { TextButton(onClick = { openPublicLink("issues/new/choose") }) { Text("Open GitHub") } },
			dismissButton = { TextButton(onClick = { supportDialog = null }) { Text("Cancel") } }
		)
	}
	if (linkError) AlertDialog(
		onDismissRequest = { linkError = false },
		title = { Text("Unable to open link") },
		text = { Text("Open github.com/ddamT3/PumpItApp in your browser.") },
		confirmButton = { TextButton(onClick = { linkError = false }) { Text("OK") } }
	)


	Column(
		modifier = modifier
			.fillMaxSize()
			.verticalScroll(rememberScrollState())
			.padding(horizontal = 12.dp, vertical = 6.dp),
		verticalArrangement = Arrangement.spacedBy(4.dp)
	) {
		Image(
			painter = painterResource(R.drawable.pumpitapp_wordmark),
			contentDescription = "PumpItApp",
			modifier = Modifier.fillMaxWidth().height(84.dp).padding(vertical = 4.dp)
		)

		Column(
			modifier = Modifier.fillMaxWidth(),
			verticalArrangement = Arrangement.Top
		) {
			Card(modifier = Modifier.fillMaxWidth()) {
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 12.dp, vertical = 8.dp),
					verticalArrangement = Arrangement.spacedBy(2.dp)
				) {
					OutlinedTextField(
						value = email,
						onValueChange = onEmailChange,
						enabled = !busy,
						label = { Text("Email") },
						modifier = Modifier.fillMaxWidth(),
						singleLine = true
					)

					OutlinedTextField(
						value = password,
						onValueChange = onPasswordChange,
						enabled = !busy,
						label = { Text("Password") },
						visualTransformation = if (passwordVisible) {
							VisualTransformation.None
						} else {
							PasswordVisualTransformation()
						},
						trailingIcon = {
							TextButton(onClick = { passwordVisible = !passwordVisible }) {
								Text(if (passwordVisible) "🙈" else "👁")
							}
						},
						modifier = Modifier.fillMaxWidth(),
						singleLine = true
					)

					Row(verticalAlignment = Alignment.CenterVertically) {
						Checkbox(
							checked = rememberMe,
							onCheckedChange = onRememberMeChange,
							enabled = !busy
						)
						Text("Remember me")
					}

					Row(verticalAlignment = Alignment.CenterVertically) {
						Checkbox(checked = automaticDataLoad, onCheckedChange = onAutomaticDataLoadChange, enabled = !busy)
						Text("Load data automatically at startup")
					}

					if (!errorMessage.isNullOrBlank()) {
						Text(
							text = errorMessage,
							color = if (messageIsSuccess) Color(0xFF2E7D32) else Color(0xFFB3261E),
							style = MaterialTheme.typography.bodyMedium
						)
					}

					Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						Button(
							onClick = { onSignInClick(email, password, rememberMe) },
							enabled = !busy,
							modifier = Modifier.weight(1f)
						) { Text(if (busy) "Loading..." else "Sign in") }
						OutlinedButton(onClick = onExit, enabled = exitEnabled, modifier = Modifier.weight(1f)) {
							Text("Exit")
						}
					}
				}
			}
		}

		Card(modifier = Modifier.fillMaxWidth()) {
			AppUpdateControls(updateModel, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp))
		}
		Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			OutlinedButton(onClick = { supportDialog = "guide" }, modifier = Modifier.weight(1f)) { Text("User Guide") }
			OutlinedButton(onClick = { supportDialog = "issue" }, modifier = Modifier.weight(1f)) { Text("Report Issue") }
		}
		OutlinedButton(onClick = onAdvancedDebug, modifier = Modifier.fillMaxWidth()) {
			Text("Advanced debug")
		}
	}
}
