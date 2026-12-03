package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Warm Creamy Scholarly Paper — Light Palette (乳白宣纸书卷色板)
val CreamPaperBackground = Color(0xFFFAF6EE)     // 乳白主纸底
val CreamPaperLuminous = Color(0xFFFFFDF8)       // 象牙亮纸卡片面
val CreamPaperLinen = Color(0xFFF3ECE0)          // 亚麻柔暖次级底色
val CreamPaperFolio = Color(0xFFECE2D1)          // 折页宣纸容器色
val CreamPaperDeckle = Color(0xFFE3D6C1)         // 书口毛边强调底色
val PaperHighlightRim = Color(0xFFFFFEFB)        // 卡片上沿柔光高光

// Backward-compatible semantic aliases
val PaperBackground = CreamPaperBackground
val PaperSurface = CreamPaperBackground
val PaperSurfaceLow = CreamPaperLinen
val PaperSurfaceContainer = CreamPaperFolio
val PaperSurfaceHigh = CreamPaperDeckle
val PaperCardElevated = CreamPaperLuminous

// Warm Ink Hierarchy (松烟墨色文字层次)
val InkPrimary = Color(0xFF231F1B)               // 暖焦墨主正文
val InkSecondary = Color(0xFF5E564C)             // 淡烟墨次级说明
val InkMuted = Color(0xFF8A8072)                 // 轻灰褐辅助注脚
val PaperHairline = Color(0xFFE1D7C6)            // 纸张细线分隔

// Warm Diffused Paper Shadow Tints (柔和暖棕卡片阴影色)
val PaperShadowAmbientLight = Color(0xFF7A5F43)  // 暖茶褐环境光漫反射影
val PaperShadowSpotLight = Color(0xFF4F3B28)     // 暖胡桃木定向柔影

// Scholarly Seal & Pigment Accents (朱砂 / 松石 / 赭石)
val VermilionSeal = Color(0xFFA63A2B)
val VermilionContainer = Color(0xFFF7DFDA)
val OnVermilionContainer = Color(0xFF410E08)

val PineInkGreen = Color(0xFF2D5A4C)
val PineContainer = Color(0xFFD6EAE2)
val OnPineContainer = Color(0xFF0E3026)

val OchreAmber = Color(0xFFB37424)
val OchreContainer = Color(0xFFF8E6C8)
val OnOchreContainer = Color(0xFF3E2405)

val ErrorCrimson = Color(0xFFBA1A1A)
val ErrorContainerLight = Color(0xFFFFDAD6)

// Warm Ink Night — Dark Palette (松烟夜读护眼色板)
val NightBackground = Color(0xFF171411)
val NightSurface = Color(0xFF171411)
val NightSurfaceLow = Color(0xFF201C18)
val NightSurfaceContainer = Color(0xFF28231D)
val NightSurfaceHigh = Color(0xFF332D25)
val NightCardElevated = Color(0xFF24201B)
val NightHighlightRim = Color(0xFF3B342B)

val NightInkPrimary = Color(0xFFF1EBDF)
val NightInkSecondary = Color(0xFFB8AEA0)
val NightHairline = Color(0xFF3E372E)

val PaperShadowAmbientDark = Color(0xFF0A0806)
val PaperShadowSpotDark = Color(0xFF000000)

val NightVermilion = Color(0xFFE07A68)
val NightVermilionContainer = Color(0xFF5B1D14)
val NightOnVermilionContainer = Color(0xFFFFDAD4)

val NightPine = Color(0xFF7BB8A3)
val NightPineContainer = Color(0xFF1B3B31)
val NightOnPineContainer = Color(0xFFCDECE0)

val NightOchre = Color(0xFFE5AE63)
val NightOchreContainer = Color(0xFF4B300B)
val NightOnOchreContainer = Color(0xFFFDE5C2)

// Platform Badge Tints
val ChatGptAccent = Color(0xFF1F6E5C)
val DeepSeekAccent = Color(0xFF2B548B)
val GenericAccent = Color(0xFF7B5E3B)
