package com.serb00.dependencyanalyzer.ui

import com.intellij.ui.JBColor
import java.awt.Color
import java.awt.Font
import javax.swing.BorderFactory
import javax.swing.border.Border

/**
 * Professional UI theme constants and utilities
 */
object UITheme {
    
    // Color palette
    object Colors {
        // Primary colors
        val PRIMARY = JBColor(Color(0x1976D2), Color(0x42A5F5))
        val PRIMARY_DARK = JBColor(Color(0x1565C0), Color(0x1976D2))
        val PRIMARY_LIGHT = JBColor(Color(0x42A5F5), Color(0x64B5F6))
        
        // Status colors
        val SUCCESS = JBColor(Color(0x388E3C), Color(0x4CAF50))
        val WARNING = JBColor(Color(0xF57C00), Color(0xFF9800))
        val ERROR = JBColor(Color(0xD32F2F), Color(0xF44336))
        val INFO = JBColor(Color(0x1976D2), Color(0x2196F3))
        
        // Analysis type colors
        val NAMESPACE_COLOR = JBColor(Color(0x689F38), Color(0x8BC34A))
        val CLASS_COLOR = JBColor(Color(0xF57C00), Color(0xFF9800))
        val SYSTEM_COLOR = JBColor(Color(0x7B1FA2), Color(0x9C27B0))
        val CIRCULAR_COLOR = JBColor(Color(0xD32F2F), Color(0xF44336))
        
        // Background colors
        val BACKGROUND_PRIMARY = JBColor.WHITE
        val BACKGROUND_SECONDARY = JBColor(Color(0xFAFAFA), Color(0x2B2B2B))
        val BACKGROUND_ACCENT = JBColor(Color(0xE3F2FD), Color(0x1E3A5F))
        
        // Text colors
        val TEXT_PRIMARY = JBColor.BLACK
        val TEXT_SECONDARY = JBColor(Color(0x666666), Color(0xBBBBBB))
        val TEXT_DISABLED = JBColor(Color(0x999999), Color(0x666666))
    }
    
    // Typography
    object Fonts {
        val HEADER = Font(Font.SANS_SERIF, Font.BOLD, 14)
        val BODY = Font(Font.SANS_SERIF, Font.PLAIN, 12)
        val SMALL = Font(Font.SANS_SERIF, Font.PLAIN, 10)
        val MONOSPACE = Font(Font.MONOSPACED, Font.PLAIN, 11)
    }
    
    // Spacing constants
    object Spacing {
        const val TINY = 2
        const val SMALL = 4
        const val MEDIUM = 8
        const val LARGE = 12
        const val XLARGE = 16
        const val XXLARGE = 24
    }
    
    // Borders
    object Borders {
        val NONE: Border = BorderFactory.createEmptyBorder()
        val THIN: Border = BorderFactory.createLineBorder(JBColor.GRAY, 1)
        val THICK: Border = BorderFactory.createLineBorder(Colors.PRIMARY, 2)
        val ROUNDED: Border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(JBColor.GRAY, 1),
            BorderFactory.createEmptyBorder(Spacing.SMALL, Spacing.MEDIUM, Spacing.SMALL, Spacing.MEDIUM)
        )
        val TOOLBAR: Border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, JBColor.GRAY),
            BorderFactory.createEmptyBorder(Spacing.MEDIUM, Spacing.MEDIUM, Spacing.MEDIUM, Spacing.MEDIUM)
        )
        val STATUS: Border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, JBColor.GRAY),
            BorderFactory.createEmptyBorder(Spacing.SMALL, Spacing.MEDIUM, Spacing.SMALL, Spacing.MEDIUM)
        )
    }
    
    // UI Constants
    object Constants {
        const val BUTTON_HEIGHT = 28
        const val ICON_SIZE = 16
        const val TOOLBAR_HEIGHT = 44
        const val STATUS_HEIGHT = 32
        const val TREE_ROW_HEIGHT = 22
    }
}