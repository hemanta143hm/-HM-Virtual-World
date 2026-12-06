package com.example.ui

import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.db.AvatarConfigEntity
import com.example.engine3d.AvatarPreviewRenderer
import com.example.engine3d.CharacterStylePalette
import com.example.model.AnimState
import com.example.model.BodyType
import com.example.model.FacialExpression
import com.example.ui.theme.IndigoBorder
import com.example.ui.theme.IndigoNight
import com.example.ui.theme.IndigoSurface
import com.example.ui.theme.SaffronGold
import com.example.ui.theme.TealBazaar
import kotlin.math.PI

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvatarCreatorScreen(
    initialAvatar: AvatarConfigEntity,
    initialPlayerName: String,
    onSave: (AvatarConfigEntity, String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var draft by remember { mutableStateOf(initialAvatar) }
    var name by remember { mutableStateOf(initialPlayerName) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Body, 1=Face, 2=Hair, 3=Style
    var previewAnim by remember { mutableStateOf(AnimState.IDLE) }
    var yawRad by remember { mutableFloatStateOf(0.18f) }
    var pitchRad by remember { mutableFloatStateOf(0.12f) }
    var zoomDist by remember { mutableFloatStateOf(2.75f) }
    var focusY by remember { mutableFloatStateOf(0.98f) }
    var autoRotate by remember { mutableStateOf(true) }

    val renderer = remember(context) {
        AvatarPreviewRenderer(
            context = context,
            avatarProvider = { draft },
            animProvider = { previewAnim },
            yawRadProvider = { yawRad },
            pitchRadProvider = { pitchRad },
            zoomDistProvider = { zoomDist },
            focusYProvider = { focusY },
            autoRotateProvider = { autoRotate }
        )
    }

    val outfitColorPalette = listOf(
        0xFFFF9F1C, // Saffron
        0xFF14B8A6, // Peacock Teal
        0xFFBE123C, // Rajwada Crimson
        0xFF2563EB, // Mumbai Cobalt
        0xFF16A34A, // Emerald
        0xFF7C3AED  // Royal Violet
    )
    val bottomColorPalette = listOf(
        0xFF1E293B, // Midnight Slate
        0xFF1E3A8A, // Denim Indigo
        0xFF7C2D12, // Earthy Maroon
        0xFF334155, // Charcoal
        0xFFD6D3D1, // Cream Linen
        0xFF0F172A  // Obsidian
    )

    val previewAnims = listOf(
        AnimState.IDLE to "Idle",
        AnimState.WALK to "Walk",
        AnimState.RUN to "Run",
        AnimState.SPRINT to "Sprint",
        AnimState.SIT to "Sit",
        AnimState.PUSHUP to "Gym",
        AnimState.DRINK_TEA to "Chai",
        AnimState.COMBAT_ATTACK to "Combat",
        AnimState.DANCE to "Dance"
    )

    Scaffold(
        modifier = Modifier.fillMaxSize().background(IndigoNight),
        contentWindowInsets = WindowInsets.safeDrawing
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp).testTag("avatar_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text("3D Character Studio", style = MaterialTheme.typography.titleLarge)
                }
                Button(
                    onClick = { onSave(draft, name) },
                    colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("save_avatar_button")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Look")
                }
            }

            // 3D Live Rigged Preview Viewport with 360 Touch Orbit + Camera Presets
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(235.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .border(1.dp, IndigoBorder, MaterialTheme.shapes.medium)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            autoRotate = false
                            yawRad += dragAmount.x * 0.012f
                            pitchRad = (pitchRad - dragAmount.y * 0.008f).coerceIn(-0.20f, 0.55f)
                        }
                    }
            ) {
                AndroidView(
                    factory = { ctx ->
                        GLSurfaceView(ctx).apply {
                            setEGLContextClientVersion(2)
                            setRenderer(renderer)
                            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                Surface(
                    color = IndigoNight.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(99.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                ) {
                    Text(
                        "Drag to rotate 360°",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                // Quick Zoom & Auto-Spin controls
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                ) {
                    IconButton(
                        onClick = {
                            zoomDist = 1.45f
                            focusY = 1.46f
                        },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(IndigoNight.copy(alpha = 0.75f)).testTag("avatar_zoom_in")
                    ) {
                        Icon(Icons.Filled.ZoomIn, contentDescription = "Close Up Face & Top", tint = SaffronGold)
                    }
                    IconButton(
                        onClick = {
                            zoomDist = 2.75f
                            focusY = 0.98f
                        },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(IndigoNight.copy(alpha = 0.75f)).testTag("avatar_zoom_out")
                    ) {
                        Icon(Icons.Filled.ZoomOut, contentDescription = "Full Body View", tint = TealBazaar)
                    }
                    IconButton(
                        onClick = {
                            autoRotate = !autoRotate
                            if (autoRotate) {
                                yawRad = 0f
                                pitchRad = 0.12f
                            }
                        },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(IndigoNight.copy(alpha = 0.75f)).testTag("avatar_reset_orbit")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Toggle Auto Rotate", tint = if (autoRotate) SaffronGold else Color.White)
                    }
                }

                // Camera Angle & Animation Preview bar along bottom of 3D viewport
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(IndigoNight.copy(alpha = 0.65f))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    listOf(
                        Triple("Front", 0f, 0.12f),
                        Triple("Side", (PI / 2.0).toFloat(), 0.10f),
                        Triple("Back", PI.toFloat(), 0.14f)
                    ).forEach { (label, yAngle, pAngle) ->
                        FilterChip(
                            selected = !autoRotate && kotlin.math.abs(yawRad - yAngle) < 0.2f,
                            onClick = {
                                autoRotate = false
                                yawRad = yAngle
                                pitchRad = pAngle
                            },
                            label = { Text(label) }
                        )
                    }
                    previewAnims.forEach { (anim, label) ->
                        FilterChip(
                            selected = previewAnim == anim,
                            onClick = { previewAnim = anim },
                            label = { Text(label) },
                            modifier = Modifier.testTag("preview_anim_${anim.name.lowercase()}")
                        )
                    }
                }
            }

            // Customization Category Tabs
            val tabs = listOf("Body", "Face", "Hair", "Outfit")
            TabRow(selectedTabIndex = selectedTab, containerColor = IndigoSurface) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = {
                            selectedTab = idx
                            when (idx) {
                                1 -> { zoomDist = 1.38f; focusY = 1.54f; autoRotate = false; yawRad = 0.12f }
                                2 -> { zoomDist = 1.48f; focusY = 1.58f; autoRotate = false; yawRad = 0.35f }
                                else -> { zoomDist = 2.75f; focusY = 0.98f }
                            }
                        },
                        text = { Text(title, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("avatar_tab_${title.lowercase()}")
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { if (it.length <= 18) name = it },
                            label = { Text("Player Display Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("avatar_name_input")
                        )

                        Text("Character Anatomy", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilterChip(
                                selected = draft.gender == "MALE",
                                onClick = { draft = draft.copy(gender = "MALE") },
                                label = { Text("Male") },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("avatar_gender_male")
                            )
                            FilterChip(
                                selected = draft.gender == "FEMALE",
                                onClick = { draft = draft.copy(gender = "FEMALE") },
                                label = { Text("Female") },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("avatar_gender_female")
                            )
                        }

                        Text("Body Build", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BodyType.entries.forEach { bt ->
                                FilterChip(
                                    selected = draft.bodyType == bt.name,
                                    onClick = { draft = draft.copy(bodyType = bt.name) },
                                    label = { Text(bt.label) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }

                        Text("Skin Tone", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CharacterStylePalette.skinTones.forEachIndexed { idx, hex ->
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex or 0xFF000000L))
                                        .border(
                                            width = if (draft.skinToneIndex == idx) 3.dp else 1.dp,
                                            color = if (draft.skinToneIndex == idx) SaffronGold else Color.White.copy(alpha = 0.3f),
                                            shape = CircleShape
                                        )
                                        .clickable { draft = draft.copy(skinToneIndex = idx) }
                                        .testTag("skin_tone_$idx")
                                )
                            }
                        }
                    }

                    1 -> {
                        Text("Face Shape", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CharacterStylePalette.faceShapeNames.forEachIndexed { idx, label ->
                                FilterChip(
                                    selected = draft.faceStyleIndex == idx,
                                    onClick = { draft = draft.copy(faceStyleIndex = idx) },
                                    label = { Text(label) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("face_shape_$idx")
                                )
                            }
                        }

                        Text("Eye Color", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CharacterStylePalette.eyeColors.forEachIndexed { idx, hex ->
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex or 0xFF000000L))
                                        .border(
                                            width = if (draft.eyeColorHex == hex) 3.dp else 1.dp,
                                            color = if (draft.eyeColorHex == hex) SaffronGold else Color.White.copy(alpha = 0.3f),
                                            shape = CircleShape
                                        )
                                        .clickable { draft = draft.copy(eyeColorHex = hex) }
                                        .testTag("eye_color_$idx")
                                )
                            }
                        }

                        Text("Facial Expression", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FacialExpression.entries.forEach { expr ->
                                FilterChip(
                                    selected = draft.facialExpression == expr.name,
                                    onClick = { draft = draft.copy(facialExpression = expr.name) },
                                    label = { Text(expr.label) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    2 -> {
                        val hName = CharacterStylePalette.hairStyleNames.getOrElse(draft.hairStyleIndex) { "Classic Crop" }
                        Text("Hairstyle ($hName)", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CharacterStylePalette.hairStyleNames.forEachIndexed { idx, label ->
                                FilterChip(
                                    selected = draft.hairStyleIndex == idx,
                                    onClick = { draft = draft.copy(hairStyleIndex = idx) },
                                    label = { Text(label) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("hair_style_$idx")
                                )
                            }
                        }

                        Text("Hair Color", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CharacterStylePalette.hairColors.forEachIndexed { idx, hex ->
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex or 0xFF000000L))
                                        .border(
                                            width = if (draft.hairColorHex == hex) 3.dp else 1.dp,
                                            color = if (draft.hairColorHex == hex) SaffronGold else Color.White.copy(alpha = 0.3f),
                                            shape = CircleShape
                                        )
                                        .clickable { draft = draft.copy(hairColorHex = hex) }
                                        .testTag("hair_color_$idx")
                                )
                            }
                        }
                    }

                    else -> {
                        Text("Outfit Style", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CharacterStylePalette.outfitPresets.forEach { opt ->
                                FilterChip(
                                    selected = draft.outfitId == opt.outfitId,
                                    onClick = {
                                        draft = draft.copy(
                                            outfitId = opt.outfitId,
                                            outfitPrimaryColor = opt.defaultPrimary,
                                            outfitSecondaryColor = opt.defaultSecondary
                                        )
                                    },
                                    label = { Text(opt.label) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("outfit_preset_${opt.outfitId}")
                                )
                            }
                        }

                        Text("Top / Kurta Color", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            outfitColorPalette.forEach { hex ->
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex or 0xFF000000L))
                                        .border(
                                            width = if (draft.outfitPrimaryColor == hex) 3.dp else 1.dp,
                                            color = if (draft.outfitPrimaryColor == hex) Color.White else Color.White.copy(alpha = 0.3f),
                                            shape = CircleShape
                                        )
                                        .clickable { draft = draft.copy(outfitPrimaryColor = hex) }
                                )
                            }
                        }

                        Text("Bottom / Pants Color", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            bottomColorPalette.forEach { hex ->
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex or 0xFF000000L))
                                        .border(
                                            width = if (draft.outfitSecondaryColor == hex) 3.dp else 1.dp,
                                            color = if (draft.outfitSecondaryColor == hex) SaffronGold else Color.White.copy(alpha = 0.3f),
                                            shape = CircleShape
                                        )
                                        .clickable { draft = draft.copy(outfitSecondaryColor = hex) }
                                )
                            }
                        }

                        Text("Footwear", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CharacterStylePalette.shoeStyleNames.forEachIndexed { idx, sName ->
                                FilterChip(
                                    selected = draft.shoeStyleIndex == idx,
                                    onClick = { draft = draft.copy(shoeStyleIndex = idx) },
                                    label = { Text(sName) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }

                        Text("Accessories", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CharacterStylePalette.accessoryOptions.forEach { acc ->
                                FilterChip(
                                    selected = draft.accessoryId == acc.id,
                                    onClick = { draft = draft.copy(accessoryId = acc.id) },
                                    label = { Text(acc.label) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("accessory_${acc.id}")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
