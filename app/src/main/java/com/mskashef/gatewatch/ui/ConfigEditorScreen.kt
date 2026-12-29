package com.mskashef.gatewatch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.data.ProfileProtocol
import com.mskashef.gatewatch.data.VpnProfileEntity
import com.mskashef.gatewatch.proxy.ParsedProxyConfig
import com.mskashef.gatewatch.proxy.ShareLinkParser
import com.mskashef.gatewatch.proxy.XrayBuildOptions
import com.mskashef.gatewatch.proxy.XrayConfigBuilder

private val VLESS_FLOWS = listOf("", "xtls-rprx-vision", "xtls-rprx-vision-udp443")
private val VMESS_SECURITY_OPTIONS = listOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero")
private val SS_METHODS = listOf(
    "2022-blake3-aes-128-gcm",
    "2022-blake3-aes-256-gcm",
    "2022-blake3-chacha20-poly1305",
    "aes-256-gcm",
    "aes-128-gcm",
    "chacha20-ietf-poly1305",
    "none"
)
private val TRANSPORTS = listOf("tcp", "ws", "grpc", "httpupgrade", "xhttp", "http")
private val TCP_HEADERS = listOf("none", "http")
private val FINGERPRINTS = listOf("", "chrome", "firefox", "safari", "ios", "android", "edge", "random", "randomized")

private const val TAB_FORM = 0
private const val TAB_JSON = 1

private data class ConfigFormState(
    val protocol: String = ProfileProtocol.VLESS,
    val name: String = "",
    val address: String = "",
    val portText: String = "443",
    val userIdOrPass: String = "",
    val method: String = "none",
    val alterIdText: String = "0",
    val flow: String = "",
    val transport: String = "tcp",
    val headerType: String = "none",
    val host: String = "",
    val path: String = "",
    val serviceName: String = "",
    val authority: String = "",
    val security: String = "tls",
    val sni: String = "",
    val fingerprint: String = "",
    val alpn: String = "",
    val publicKey: String = "",
    val shortId: String = "",
    val spiderX: String = "",
    val pinnedPeerCertSha256: String = "",
    val verifyPeerCertByName: String = "",
    val allowInsecure: Boolean = false
) {
    fun toParsedConfig(): ParsedProxyConfig = ParsedProxyConfig(
        name = name.trim(),
        protocol = protocol,
        address = address.trim(),
        port = portText.trim().toIntOrNull() ?: 0,
        userIdOrPass = userIdOrPass.trim(),
        method = method.trim(),
        alterId = alterIdText.trim().toIntOrNull() ?: 0,
        flow = flow.trim(),
        transport = if (protocol == ProfileProtocol.SHADOWSOCKS) "tcp" else transport,
        headerType = headerType,
        host = host.trim(),
        path = path.trim(),
        serviceName = serviceName.trim(),
        authority = authority.trim(),
        security = if (protocol == ProfileProtocol.SHADOWSOCKS) "none" else security,
        sni = sni.trim(),
        fingerprint = fingerprint.trim(),
        alpn = alpn.trim(),
        publicKey = publicKey.trim(),
        shortId = shortId.trim(),
        spiderX = spiderX.trim(),
        pinnedPeerCertSha256 = ShareLinkParser.normalizePinnedCertSha256(pinnedPeerCertSha256),
        verifyPeerCertByName = verifyPeerCertByName.trim(),
        allowInsecure = false,
        rawConfig = ""
    )

    companion object {
        fun fromParsed(cfg: ParsedProxyConfig): ConfigFormState = ConfigFormState(
            protocol = cfg.protocol,
            name = cfg.name,
            address = cfg.address,
            portText = cfg.port.toString(),
            userIdOrPass = cfg.userIdOrPass,
            method = cfg.method,
            alterIdText = cfg.alterId.toString(),
            flow = cfg.flow,
            transport = cfg.transport,
            headerType = cfg.headerType,
            host = cfg.host,
            path = cfg.path,
            serviceName = cfg.serviceName,
            authority = cfg.authority,
            security = cfg.security,
            sni = cfg.sni,
            fingerprint = cfg.fingerprint,
            alpn = cfg.alpn,
            publicKey = cfg.publicKey,
            shortId = cfg.shortId,
            spiderX = cfg.spiderX,
            pinnedPeerCertSha256 = cfg.pinnedPeerCertSha256,
            verifyPeerCertByName = cfg.verifyPeerCertByName,
            allowInsecure = cfg.allowInsecure
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigEditorScreen(
    profile: VpnProfileEntity?,
    buildOptions: XrayBuildOptions,
    socksPort: Int,
    onSave: (existing: VpnProfileEntity?, updated: VpnProfileEntity) -> Unit,
    onBack: () -> Unit
) {
    // Use plain non-null keys to avoid repeated safe-call implications inside remember delegates (Kotlin K2 perf)
    val isCreating = profile == null
    val profileKey = profile?.id ?: -1L
    val profileName = profile?.name.orEmpty()
    val profileRaw = profile?.rawConfig.orEmpty()
    val wasRawJson = profile != null && (
        profile.protocol == ProfileProtocol.RAW_JSON || profileRaw.trim().startsWith("{")
        )

    val initialForm = remember(profileKey, profileRaw) {
        if (profile == null) {
            ParsedProxyConfig(
                name = "",
                protocol = ProfileProtocol.VLESS,
                address = "",
                port = 443,
                userIdOrPass = "",
                method = "none",
                transport = "tcp",
                security = "tls",
                rawConfig = ""
            )
        } else {
            ShareLinkParser.extractFormConfig(profileRaw, fallbackName = profileName)
        }
    }

    val initialJson = remember(profileKey, profileRaw) {
        when {
            profile == null -> ""
            profileRaw.trim().startsWith("{") ->
                XrayConfigBuilder.validateAndFormatJson(profileRaw).getOrDefault(profileRaw)
            else -> XrayConfigBuilder.build(
                rawConfig = profileRaw,
                socksPort = socksPort,
                options = buildOptions
            ).getOrDefault(profileRaw)
        }
    }

    val initialFormState = remember(profileKey, profileRaw) {
        if (initialForm != null) ConfigFormState.fromParsed(initialForm)
        else ConfigFormState(name = profileName)
    }

    var activeTab by remember(profileKey) {
        mutableIntStateOf(if (initialForm != null) TAB_FORM else TAB_JSON)
    }
    var form by remember(profileKey) {
        mutableStateOf(initialFormState)
    }
    var formDirty by remember(profileKey) { mutableStateOf(isCreating) }
    var jsonDirty by remember(profileKey) { mutableStateOf(false) }
    var jsonText by remember(profileKey) { mutableStateOf(initialJson) }
    var statusMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val hasUnsavedChanges = (form != initialFormState) || (jsonDirty && jsonText != initialJson)

    fun requestExit() {
        if (hasUnsavedChanges) {
            showDiscardDialog = true
        } else {
            onBack()
        }
    }

    BackHandler { requestExit() }

    val errInvalidAddress = stringResource(R.string.editor_err_address)
    val errInvalidPort = stringResource(R.string.editor_err_port)
    val errMissingAuth = stringResource(R.string.editor_err_auth)
    val errMissingPubKey = stringResource(R.string.editor_err_reality_pbk)
    val errMissingMethod = stringResource(R.string.editor_err_ss_method)
    val errInvalidPcs = stringResource(R.string.editor_err_pcs_invalid)
    val errFormUnavailable = stringResource(R.string.editor_form_unavailable)

    fun updateForm(clearError: Boolean = false, transform: (ConfigFormState) -> ConfigFormState) {
        form = transform(form)
        formDirty = true
        if (clearError) statusMessage = null
    }

    fun validateForm(): String? {
        if (form.address.trim().isEmpty()) return errInvalidAddress
        val port = form.portText.trim().toIntOrNull() ?: 0
        if (port !in 1..65535) return errInvalidPort
        if (form.userIdOrPass.trim().isEmpty()) return errMissingAuth
        if (form.protocol == ProfileProtocol.SHADOWSOCKS && form.method.trim().isEmpty()) return errMissingMethod
        if (form.protocol != ProfileProtocol.SHADOWSOCKS && form.security == "reality" && form.publicKey.trim().isEmpty()) {
            return errMissingPubKey
        }
        if (form.protocol != ProfileProtocol.SHADOWSOCKS &&
            form.security == "tls" &&
            !ShareLinkParser.isValidPinnedCertSha256(form.pinnedPeerCertSha256)
        ) {
            return errInvalidPcs
        }
        return null
    }

    fun switchTab(target: Int) {
        if (target == activeTab) return
        statusMessage = null
        if (target == TAB_JSON) {
            if (formDirty || jsonText.isBlank()) {
                val cfg = form.toParsedConfig()
                if (cfg.address.isNotBlank() && cfg.port in 1..65535 && cfg.userIdOrPass.isNotBlank()) {
                    val shareLink = ShareLinkParser.toShareLink(cfg)
                    XrayConfigBuilder.build(shareLink, socksPort = socksPort, options = buildOptions)
                        .onSuccess {
                            jsonText = it
                            formDirty = false
                            jsonDirty = false
                        }
                }
            }
            activeTab = TAB_JSON
        } else {
            if (jsonDirty || initialForm == null) {
                val extracted = ShareLinkParser.extractFormConfig(jsonText, fallbackName = form.name)
                if (extracted != null) {
                    form = ConfigFormState.fromParsed(extracted)
                    jsonDirty = false
                    formDirty = false
                    activeTab = TAB_FORM
                } else {
                    statusMessage = false to errFormUnavailable
                }
            } else {
                activeTab = TAB_FORM
            }
        }
    }

    fun handleSave() {
        if (activeTab == TAB_FORM) {
            val err = validateForm()
            if (err != null) {
                statusMessage = false to err
                return
            }
            val cfg = form.toParsedConfig()
            val shareLink = ShareLinkParser.toShareLink(cfg)
            val displayName = cfg.name.ifBlank { "${cfg.address}:${cfg.port}" }
            val base = profile ?: VpnProfileEntity(
                name = displayName,
                protocol = cfg.protocol,
                address = cfg.address,
                port = cfg.port,
                transport = cfg.transport,
                security = cfg.security,
                rawConfig = shareLink
            )
            val updated = base.copy(
                name = displayName,
                protocol = cfg.protocol,
                address = cfg.address,
                port = cfg.port,
                transport = cfg.transport,
                security = cfg.security,
                rawConfig = shareLink
            )
            statusMessage = true to "OK"
            onSave(profile, updated)
        } else {
            val res = XrayConfigBuilder.validateAndFormatJson(jsonText)
            res.fold(
                onSuccess = { formatted ->
                    jsonText = formatted
                    val parsed = ShareLinkParser.parse(formatted).getOrNull()
                    val displayName = form.name.trim().ifBlank { parsed?.name ?: profileName.ifBlank { "JSON" } }
                    val base = profile ?: VpnProfileEntity(
                        name = displayName,
                        protocol = ProfileProtocol.RAW_JSON,
                        address = parsed?.address ?: "custom",
                        port = parsed?.port ?: 0,
                        transport = parsed?.transport ?: "tcp",
                        security = parsed?.security ?: "none",
                        rawConfig = formatted
                    )
                    val updated = base.copy(
                        name = displayName,
                        protocol = ProfileProtocol.RAW_JSON,
                        address = parsed?.address ?: base.address,
                        port = parsed?.port ?: base.port,
                        transport = parsed?.transport ?: base.transport,
                        security = parsed?.security ?: base.security,
                        rawConfig = formatted
                    )
                    statusMessage = true to "OK"
                    onSave(profile, updated)
                },
                onFailure = { err ->
                    statusMessage = false to (err.message ?: "Invalid JSON")
                }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isCreating) stringResource(R.string.editor_new_title) else profileName,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::requestExit) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    TextButton(onClick = ::handleSave) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                        Text(stringResource(R.string.editor_save), fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = activeTab) {
                Tab(
                    selected = activeTab == TAB_FORM,
                    onClick = { switchTab(TAB_FORM) },
                    text = { Text(stringResource(R.string.editor_tab_form), fontWeight = FontWeight.SemiBold) },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) }
                )
                Tab(
                    selected = activeTab == TAB_JSON,
                    onClick = { switchTab(TAB_JSON) },
                    text = { Text(stringResource(R.string.editor_tab_json), fontWeight = FontWeight.SemiBold) },
                    icon = { Icon(Icons.Rounded.Code, contentDescription = null) }
                )
            }

            val st = statusMessage
            if (st != null && !st.first) {
                Surface(
                    color = Color(0xFFEF4444).copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = st.second,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFEF4444),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (activeTab == TAB_FORM) {
                ConfigFormBody(
                    form = form,
                    wasRawJson = wasRawJson,
                    onUpdate = ::updateForm
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val res = XrayConfigBuilder.validateAndFormatJson(jsonText)
                            res.fold(
                                onSuccess = { formatted ->
                                    jsonText = formatted
                                    statusMessage = true to "JSON valid"
                                },
                                onFailure = { err ->
                                    statusMessage = false to (err.message ?: "Invalid JSON")
                                }
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                        Text(stringResource(R.string.editor_validate_format))
                    }

                    if (st != null && st.first) {
                        Text(
                            text = stringResource(R.string.editor_valid_ok),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF10B981)
                        )
                    }

                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = {
                            jsonText = it
                            jsonDirty = true
                            statusMessage = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            textDirection = TextDirection.Ltr
                        ),
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.editor_unsaved_title)) },
            text = { Text(stringResource(R.string.editor_unsaved_desc)) },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.editor_discard_exit),
                        color = Color(0xFFEF4444),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }
}

@Composable
private fun ConfigFormBody(
    form: ConfigFormState,
    wasRawJson: Boolean,
    onUpdate: (clearError: Boolean, (ConfigFormState) -> ConfigFormState) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (wasRawJson) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = stringResource(R.string.editor_json_to_form_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Protocol selector chips
        EditorSectionCard(title = stringResource(R.string.editor_section_protocol)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val protocols = listOf(
                    ProfileProtocol.VLESS to "VLESS",
                    ProfileProtocol.VMESS to "VMess",
                    ProfileProtocol.TROJAN to "Trojan",
                    ProfileProtocol.SHADOWSOCKS to "Shadowsocks"
                )
                protocols.forEach { (code, label) ->
                    FilterChip(
                        selected = form.protocol == code,
                        onClick = {
                            if (form.protocol != code) {
                                onUpdate(true) { s ->
                                    when (code) {
                                        ProfileProtocol.VLESS -> s.copy(
                                            protocol = code,
                                            method = if (s.method in listOf("none", "")) s.method else "none"
                                        )
                                        ProfileProtocol.VMESS -> s.copy(
                                            protocol = code,
                                            method = if (s.method in VMESS_SECURITY_OPTIONS) s.method else "auto",
                                            security = if (s.security == "reality") "tls" else s.security,
                                            flow = ""
                                        )
                                        ProfileProtocol.TROJAN -> s.copy(
                                            protocol = code,
                                            flow = "",
                                            security = if (s.security == "none") "tls" else s.security
                                        )
                                        else -> s.copy(
                                            protocol = code,
                                            method = if (s.method in SS_METHODS) s.method else "aes-256-gcm",
                                            security = "none",
                                            transport = "tcp",
                                            flow = ""
                                        )
                                    }
                                }
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }
        }

        // Server endpoint card
        EditorSectionCard(title = stringResource(R.string.editor_section_server)) {
            OutlinedTextField(
                value = form.name,
                onValueChange = { v -> onUpdate(false) { it.copy(name = v) } },
                label = { Text(stringResource(R.string.editor_field_name)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LtrTextField(
                    value = form.address,
                    onValueChange = { v -> onUpdate(true) { it.copy(address = v) } },
                    label = stringResource(R.string.editor_field_address),
                    placeholder = "example.com",
                    modifier = Modifier.weight(2f)
                )
                LtrTextField(
                    value = form.portText,
                    onValueChange = { v ->
                        if (v.length <= 5 && v.all(Char::isDigit)) {
                            onUpdate(true) { it.copy(portText = v) }
                        }
                    },
                    label = stringResource(R.string.editor_field_port),
                    placeholder = "443",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Auth card (protocol specific)
        EditorSectionCard(title = stringResource(R.string.editor_section_auth)) {
            when (form.protocol) {
                ProfileProtocol.VLESS -> {
                    LtrTextField(
                        value = form.userIdOrPass,
                        onValueChange = { v -> onUpdate(true) { it.copy(userIdOrPass = v) } },
                        label = stringResource(R.string.editor_field_uuid),
                        placeholder = "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx",
                        modifier = Modifier.fillMaxWidth()
                    )
                    LtrTextField(
                        value = form.method,
                        onValueChange = { v -> onUpdate(false) { it.copy(method = v) } },
                        label = stringResource(R.string.editor_field_encryption),
                        placeholder = "none",
                        modifier = Modifier.fillMaxWidth()
                    )
                    DropdownField(
                        label = stringResource(R.string.editor_field_flow),
                        selected = form.flow,
                        options = VLESS_FLOWS,
                        displayLabel = { it.ifEmpty { stringResource(R.string.editor_option_none) } },
                        onSelect = { v -> onUpdate(false) { it.copy(flow = v) } }
                    )
                }

                ProfileProtocol.VMESS -> {
                    LtrTextField(
                        value = form.userIdOrPass,
                        onValueChange = { v -> onUpdate(true) { it.copy(userIdOrPass = v) } },
                        label = stringResource(R.string.editor_field_uuid),
                        placeholder = "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LtrTextField(
                            value = form.alterIdText,
                            onValueChange = { v ->
                                if (v.all(Char::isDigit)) onUpdate(false) { it.copy(alterIdText = v) }
                            },
                            label = stringResource(R.string.editor_field_alter_id),
                            placeholder = "0",
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f)
                        )
                        DropdownField(
                            label = stringResource(R.string.editor_field_security_method),
                            selected = form.method,
                            options = VMESS_SECURITY_OPTIONS,
                            onSelect = { v -> onUpdate(false) { it.copy(method = v) } },
                            modifier = Modifier.weight(1.6f)
                        )
                    }
                }

                ProfileProtocol.TROJAN -> {
                    LtrTextField(
                        value = form.userIdOrPass,
                        onValueChange = { v -> onUpdate(true) { it.copy(userIdOrPass = v) } },
                        label = stringResource(R.string.editor_field_password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                ProfileProtocol.SHADOWSOCKS -> {
                    DropdownField(
                        label = stringResource(R.string.editor_field_ss_method),
                        selected = form.method,
                        options = SS_METHODS,
                        onSelect = { v -> onUpdate(true) { it.copy(method = v) } }
                    )
                    LtrTextField(
                        value = form.userIdOrPass,
                        onValueChange = { v -> onUpdate(true) { it.copy(userIdOrPass = v) } },
                        label = stringResource(R.string.editor_field_password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Transport & Security (for VLESS / VMess / Trojan)
        if (form.protocol != ProfileProtocol.SHADOWSOCKS) {
            EditorSectionCard(title = stringResource(R.string.editor_section_transport)) {
                DropdownField(
                    label = stringResource(R.string.editor_field_network),
                    selected = form.transport,
                    options = TRANSPORTS,
                    displayLabel = { it.uppercase() },
                    onSelect = { v -> onUpdate(false) { it.copy(transport = v) } }
                )
                when (form.transport) {
                    "tcp" -> {
                        DropdownField(
                            label = stringResource(R.string.editor_field_header_type),
                            selected = form.headerType,
                            options = TCP_HEADERS,
                            onSelect = { v -> onUpdate(false) { it.copy(headerType = v) } }
                        )
                        if (form.headerType.equals("http", ignoreCase = true)) {
                            LtrTextField(
                                value = form.host,
                                onValueChange = { v -> onUpdate(false) { it.copy(host = v) } },
                                label = stringResource(R.string.editor_field_host),
                                modifier = Modifier.fillMaxWidth()
                            )
                            LtrTextField(
                                value = form.path,
                                onValueChange = { v -> onUpdate(false) { it.copy(path = v) } },
                                label = stringResource(R.string.editor_field_path),
                                placeholder = "/",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    "grpc" -> {
                        LtrTextField(
                            value = form.serviceName,
                            onValueChange = { v -> onUpdate(false) { it.copy(serviceName = v) } },
                            label = stringResource(R.string.editor_field_service_name),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LtrTextField(
                            value = form.authority,
                            onValueChange = { v -> onUpdate(false) { it.copy(authority = v) } },
                            label = stringResource(R.string.editor_field_authority),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    else -> {
                        LtrTextField(
                            value = form.host,
                            onValueChange = { v -> onUpdate(false) { it.copy(host = v) } },
                            label = stringResource(R.string.editor_field_host),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LtrTextField(
                            value = form.path,
                            onValueChange = { v -> onUpdate(false) { it.copy(path = v) } },
                            label = stringResource(R.string.editor_field_path),
                            placeholder = "/",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            EditorSectionCard(title = stringResource(R.string.editor_section_security)) {
                val secOptions = if (form.protocol == ProfileProtocol.VMESS) {
                    listOf("none", "tls")
                } else {
                    listOf("none", "tls", "reality")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    secOptions.forEach { sec ->
                        FilterChip(
                            selected = form.security == sec,
                            onClick = {
                                onUpdate(true) { s ->
                                    s.copy(
                                        security = sec,
                                        fingerprint = if (sec == "reality" && s.fingerprint.isBlank()) "chrome" else s.fingerprint
                                    )
                                }
                            },
                            label = {
                                Text(
                                    when (sec) {
                                        "tls" -> "TLS"
                                        "reality" -> "REALITY"
                                        else -> stringResource(R.string.editor_option_none)
                                    }
                                )
                            }
                        )
                    }
                }

                if (form.security == "tls" || form.security == "reality") {
                    LtrTextField(
                        value = form.sni,
                        onValueChange = { v -> onUpdate(false) { it.copy(sni = v) } },
                        label = stringResource(R.string.editor_field_sni),
                        placeholder = "example.com",
                        modifier = Modifier.fillMaxWidth()
                    )
                    DropdownField(
                        label = stringResource(R.string.editor_field_fingerprint),
                        selected = form.fingerprint,
                        options = FINGERPRINTS,
                        displayLabel = { it.ifEmpty { stringResource(R.string.editor_option_default) } },
                        onSelect = { v -> onUpdate(false) { it.copy(fingerprint = v) } }
                    )
                }

                if (form.security == "tls") {
                    LtrTextField(
                        value = form.alpn,
                        onValueChange = { v -> onUpdate(false) { it.copy(alpn = v) } },
                        label = stringResource(R.string.editor_field_alpn),
                        placeholder = "h2,http/1.1",
                        modifier = Modifier.fillMaxWidth()
                    )
                    LtrTextField(
                        value = form.pinnedPeerCertSha256,
                        onValueChange = { v -> onUpdate(true) { it.copy(pinnedPeerCertSha256 = v) } },
                        label = stringResource(R.string.editor_field_pcs),
                        placeholder = "64-char SHA-256 hex (optional)",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = stringResource(R.string.editor_field_pcs_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LtrTextField(
                        value = form.verifyPeerCertByName,
                        onValueChange = { v -> onUpdate(false) { it.copy(verifyPeerCertByName = v) } },
                        label = stringResource(R.string.editor_field_vcn),
                        placeholder = "example.com",
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (form.allowInsecure && form.pinnedPeerCertSha256.isBlank()) {
                        Text(
                            text = stringResource(R.string.editor_legacy_allow_insecure_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                if (form.security == "reality") {
                    LtrTextField(
                        value = form.publicKey,
                        onValueChange = { v -> onUpdate(true) { it.copy(publicKey = v) } },
                        label = stringResource(R.string.editor_field_pbk),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LtrTextField(
                            value = form.shortId,
                            onValueChange = { v -> onUpdate(false) { it.copy(shortId = v) } },
                            label = stringResource(R.string.editor_field_sid),
                            modifier = Modifier.weight(1f)
                        )
                        LtrTextField(
                            value = form.spiderX,
                            onValueChange = { v -> onUpdate(false) { it.copy(spiderX = v) } },
                            label = stringResource(R.string.editor_field_spx),
                            placeholder = "/",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun EditorSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun LtrTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Ascii
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownField(
    label: String,
    selected: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    displayLabel: @Composable (String) -> String = { it },
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = displayLabel(selected),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { opt ->
                DropdownMenuItem(
                    text = { Text(displayLabel(opt)) },
                    onClick = {
                        onSelect(opt)
                        expanded = false
                    }
                )
            }
        }
    }
}
