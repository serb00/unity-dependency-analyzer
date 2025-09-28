package com.serb00.dependencyanalyzer.utils

import com.serb00.dependencyanalyzer.models.DependencyGraph
import com.serb00.dependencyanalyzer.models.DependencyDetail
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/**
 * Utility class for exporting dependency graphs to Graphviz DOT format
 * Ported from Python analyze_dependencies.py lines 333-386
 */
object GraphvizExporter {
    
    /**
     * Generate DOT format content with color coding and descriptions
     * @param graph The dependency graph to export
     * @return DOT format string
     */
    fun generateDotContent(graph: DependencyGraph): String {
        val dependencies = graph.nodes.mapValues { (_, node) -> node.dependencies }
        val circularDeps = graph.circularDependencies
        val dependencyDetails = graph.nodes.mapValues { (_, node) -> node.details }
        
        val dotContent = StringBuilder()
        dotContent.appendLine("digraph Dependencies {")
        dotContent.appendLine("  rankdir=TB;")
        dotContent.appendLine("  node [shape=box, style=filled];")
        dotContent.appendLine("  edge [fontsize=8];")
        dotContent.appendLine()
        
        // Find all nodes involved in circular dependencies
        val circularNodes = CircularDependencyDetector.getCircularNodes(circularDeps)
        
        // Add nodes with color coding
        val allNodes = mutableSetOf<String>()
        allNodes.addAll(dependencies.keys)
        dependencies.values.forEach { deps -> allNodes.addAll(deps) }
        
        for (node in allNodes) {
            val color = if (node in circularNodes) "lightcoral" else "lightgreen"
            val escapedNode = node.replace("\"", "\\\"")
            dotContent.appendLine("  \"$escapedNode\" [fillcolor=$color];")
        }
        
        dotContent.appendLine()
        
        // Add edges with color coding and labels
        for ((fromNode, deps) in dependencies) {
            for (toNode in deps) {
                val edgeColor = if (Pair(fromNode, toNode) in circularDeps) "red" else "darkgreen"
                val escapedFrom = fromNode.replace("\"", "\\\"")
                val escapedTo = toNode.replace("\"", "\\\"")
                
                // Add dependency description as edge label ONLY for circular (red) dependencies
                var label = ""
                if (edgeColor == "red" && fromNode in dependencyDetails) {
                    val nodeDetails = dependencyDetails[fromNode] ?: emptyList()
                    for (detail in nodeDetails) {
                        if (detail.targetName == toNode) {
                            val reasons = detail.reasons
                            label = when {
                                reasons.size <= 2 -> reasons.joinToString("\\n")
                                else -> "${reasons[0]}\\n...and ${reasons.size - 1} more"
                            }
                            // Escape special characters in labels
                            label = label.replace("\"", "\\\"").replace("\n", "\\n")
                            break
                        }
                    }
                }
                
                if (label.isNotEmpty()) {
                    dotContent.appendLine("  \"$escapedFrom\" -> \"$escapedTo\" [color=$edgeColor, label=\"$label\"];")
                } else {
                    dotContent.appendLine("  \"$escapedFrom\" -> \"$escapedTo\" [color=$edgeColor];")
                }
            }
        }
        
        dotContent.appendLine("}")
        return dotContent.toString()
    }
    
    /**
     * Copy text to clipboard
     * @param text The text to copy
     * @return true if successful, false otherwise
     */
    fun copyToClipboard(text: String): Boolean {
        return try {
            val toolkit = Toolkit.getDefaultToolkit()
            val clipboard = toolkit.systemClipboard
            val selection = StringSelection(text)
            clipboard.setContents(selection, null)
            true
        } catch (e: Exception) {
            false
        }
    }
    
    /**
     * Export dependency graph to DOT format and copy to clipboard
     * @param graph The dependency graph to export
     * @return true if successfully copied to clipboard
     */
    fun exportToClipboard(graph: DependencyGraph): Boolean {
        val dotContent = generateDotContent(graph)
        return copyToClipboard(dotContent)
    }
}