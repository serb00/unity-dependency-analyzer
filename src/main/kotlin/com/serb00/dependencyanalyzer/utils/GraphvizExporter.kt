package com.serb00.dependencyanalyzer.utils

import com.serb00.dependencyanalyzer.models.DependencyGraph
import com.serb00.dependencyanalyzer.models.AnalysisType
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
        return generateDotContent(graph, graph.analysisType)
    }
    
    /**
     * Generate DOT format content with color coding and descriptions
     * @param graph The dependency graph to export
     * @param analysisType The type of analysis to determine layout
     * @return DOT format string
     */
    fun generateDotContent(graph: DependencyGraph, analysisType: AnalysisType): String {
        val dependencies = graph.nodes.mapValues { (_, node) -> node.dependencies }
        val circularDeps = graph.circularDependencies
        val dependencyDetails = graph.nodes.mapValues { (_, node) -> node.details }
        
        println("DEBUG GraphvizExporter: Processing ${dependencies.size} nodes, ${circularDeps.size} circular dependencies")
        println("DEBUG: Circular dependencies detected:")
        circularDeps.forEach { (from, to) ->
            println("DEBUG:   $from -> $to")
        }
        
        return if (analysisType == AnalysisType.CLASS) {
            generateClassesByNamespace(dependencies, circularDeps, dependencyDetails)
        } else {
            generateStandardLayout(dependencies, circularDeps, dependencyDetails)
        }
    }
    
    private fun generateClassesByNamespace(
        dependencies: Map<String, List<String>>,
        circularDeps: Set<Pair<String, String>>,
        dependencyDetails: Map<String, List<com.serb00.dependencyanalyzer.models.DependencyDetail>>
    ): String {
        val dotContent = StringBuilder()
        dotContent.appendLine("digraph Dependencies {")
        dotContent.appendLine("  rankdir=LR;")
        dotContent.appendLine("  node [shape=box, style=filled];")
        dotContent.appendLine("  edge [fontsize=8];")
        dotContent.appendLine()
        
        // Find all nodes involved in circular dependencies
        val circularNodes = CircularDependencyDetector.getCircularNodes(circularDeps)
        println("DEBUG: Nodes marked as circular: $circularNodes")
        
        // Get all nodes
        val allNodes = mutableSetOf<String>()
        allNodes.addAll(dependencies.keys)
        dependencies.values.forEach { deps -> allNodes.addAll(deps) }
        
        // Group nodes by namespace
        val nodesByNamespace = allNodes.groupBy { node ->
            val parts = node.split(".")
            if (parts.size > 1) parts[0] else "Global"
        }
        
        // Create subgraphs for each namespace
        nodesByNamespace.forEach { (namespace, nodes) ->
            if (nodes.isNotEmpty()) {
                dotContent.appendLine("  subgraph cluster_$namespace {")
                dotContent.appendLine("    label=\"$namespace\";")
                dotContent.appendLine("    color=lightgrey;")
                dotContent.appendLine("    style=filled;")
                dotContent.appendLine("    fillcolor=white;")
                dotContent.appendLine()
                
                // Add nodes in this namespace with color coding
                nodes.forEach { node ->
                    val color = if (node in circularNodes) "lightcoral" else "lightblue"
                    val escapedNode = node.replace("\"", "\\\"")
                    dotContent.appendLine("    \"$escapedNode\" [fillcolor=$color];")
                }
                
                // Add rank constraint to keep classes in the same namespace at the same level
                if (nodes.size > 1) {
                    dotContent.appendLine()
                    dotContent.append("    { rank=same;")
                    nodes.forEach { node ->
                        val escapedNode = node.replace("\"", "\\\"")
                        dotContent.append(" \"$escapedNode\";")
                    }
                    dotContent.appendLine(" }")
                }
                
                dotContent.appendLine("  }")
                dotContent.appendLine()
            }
        }
        
        // Add edges (outside of subgraphs)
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
    
    private fun generateStandardLayout(
        dependencies: Map<String, List<String>>,
        circularDeps: Set<Pair<String, String>>,
        dependencyDetails: Map<String, List<com.serb00.dependencyanalyzer.models.DependencyDetail>>
    ): String {
        val dotContent = StringBuilder()
        dotContent.appendLine("digraph Dependencies {")
        dotContent.appendLine("  rankdir=LR;")
        dotContent.appendLine("  node [shape=box, style=filled];")
        dotContent.appendLine("  edge [fontsize=8];")
        dotContent.appendLine()
        
        // Find all nodes involved in circular dependencies
        val circularNodes = CircularDependencyDetector.getCircularNodes(circularDeps)
        println("DEBUG: Nodes marked as circular: $circularNodes")
        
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
                
                // Debug the specific case mentioned by user
                if ((fromNode.contains("EntitiesReferencesAuthoring") && toNode.contains("Combat.Bullet")) ||
                    (fromNode.contains("Combat.Bullet") && toNode.contains("EntitiesReferences"))) {
                    println("DEBUG: Processing edge $fromNode -> $toNode")
                    println("DEBUG:   Edge pair: ${Pair(fromNode, toNode)}")
                    println("DEBUG:   Is in circularDeps: ${Pair(fromNode, toNode) in circularDeps}")
                    println("DEBUG:   Color: $edgeColor")
                }
                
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
        } catch (_: Exception) {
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
    
    /**
     * Export dependency graph to DOT format and copy to clipboard
     * @param graph The dependency graph to export
     * @param analysisType The type of analysis to determine layout
     * @return true if successfully copied to clipboard
     */
    fun exportToClipboard(graph: DependencyGraph, analysisType: AnalysisType): Boolean {
        val dotContent = generateDotContent(graph, analysisType)
        return copyToClipboard(dotContent)
    }
}