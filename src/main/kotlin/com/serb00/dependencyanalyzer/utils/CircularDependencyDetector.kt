package com.serb00.dependencyanalyzer.utils

/**
 * Utility class for detecting circular dependencies using DFS algorithm
 * Ported from Python analyze_dependencies.py lines 25-132
 */
object CircularDependencyDetector {
    
    /**
     * Find circular dependencies using DFS
     * @param dependencies Map of node -> list of dependencies
     * @return Set of circular dependency edges
     */
    fun findCircularDependencies(dependencies: Map<String, List<String>>): Set<Pair<String, String>> {
        val circularDeps = mutableSetOf<Pair<String, String>>()
        val circularNodes = mutableSetOf<String>()
        val visited = mutableSetOf<String>()
        val recStack = mutableSetOf<String>()
        
        fun dfs(node: String, path: MutableList<String>): Boolean {
            if (node in recStack) {
                // Found a cycle - add all edges in the cycle
                val cycleStart = path.indexOf(node)
                if (cycleStart >= 0) {
                    val cycle = path.subList(cycleStart, path.size) + node
                    for (i in 0 until cycle.size - 1) {
                        circularDeps.add(Pair(cycle[i], cycle[i + 1]))
                        circularNodes.add(cycle[i])
                        circularNodes.add(cycle[i + 1])
                    }
                } else {
                    // Node not in path, just add the direct edge
                    if (path.isNotEmpty()) {
                        circularDeps.add(Pair(path.last(), node))
                        circularNodes.add(path.last())
                        circularNodes.add(node)
                    }
                }
                return true
            }
            
            if (node in visited) {
                return false
            }
            
            visited.add(node)
            recStack.add(node)
            
            for (neighbor in dependencies[node] ?: emptyList()) {
                val newPath = path.toMutableList()
                newPath.add(node)
                if (dfs(neighbor, newPath)) {
                    return true
                }
            }
            
            recStack.remove(node)
            return false
        }
        
        // Run DFS from each unvisited node
        for (node in dependencies.keys) {
            if (node !in visited) {
                dfs(node, mutableListOf())
            }
        }
        
        // Filter to only include truly circular edges
        return circularDeps.filter { (from, to) ->
            isEdgeTrulyCircular(from, to, dependencies)
        }.toSet()
    }
    
    /**
     * Check if a specific edge is part of a circular path
     */
    private fun isEdgeTrulyCircular(fromNode: String, toNode: String, dependencies: Map<String, List<String>>): Boolean {
        val visitedForPath = mutableSetOf<String>()
        
        fun canReachBack(current: String, target: String): Boolean {
            if (current == target) {
                return true
            }
            if (current in visitedForPath) {
                return false
            }
            visitedForPath.add(current)
            
            for (neighbor in dependencies[current] ?: emptyList()) {
                if (canReachBack(neighbor, target)) {
                    return true
                }
            }
            return false
        }
        
        return canReachBack(toNode, fromNode)
    }
    
    /**
     * Get all nodes that are part of circular dependencies
     */
    fun getCircularNodes(circularDependencies: Set<Pair<String, String>>): Set<String> {
        val circularNodes = mutableSetOf<String>()
        for ((from, to) in circularDependencies) {
            circularNodes.add(from)
            circularNodes.add(to)
        }
        return circularNodes
    }
}