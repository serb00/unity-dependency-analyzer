package com.serb00.dependencyanalyzer.ui

import com.intellij.openapi.util.IconLoader
import javax.swing.Icon

/**
 * Central icon registry for the dependency analyzer plugin
 */
object Icons {
    private const val ICON_PATH = "/icons/"
    
    val DEPENDENCY_ANALYZER: Icon = IconLoader.getIcon("${ICON_PATH}dependency-analyzer-icon.svg", Icons::class.java)
    val NAMESPACE: Icon = IconLoader.getIcon("${ICON_PATH}namespace-icon.svg", Icons::class.java)
    val CLASS: Icon = IconLoader.getIcon("${ICON_PATH}class-icon.svg", Icons::class.java)
    val SYSTEM: Icon = IconLoader.getIcon("${ICON_PATH}system-icon.svg", Icons::class.java)
    val EXPORT: Icon = IconLoader.getIcon("${ICON_PATH}export-icon.svg", Icons::class.java)
    val CIRCULAR_DEPENDENCY: Icon = IconLoader.getIcon("${ICON_PATH}circular-dependency-icon.svg", Icons::class.java)
    val PROGRESS: Icon = IconLoader.getIcon("${ICON_PATH}progress-icon.svg", Icons::class.java)
}