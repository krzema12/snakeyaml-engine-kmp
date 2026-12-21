package it.krzeminski.snakeyaml.engine.kmp.internal.utils

import it.krzeminski.snakeyaml.engine.kmp.exceptions.ComposerException
import it.krzeminski.snakeyaml.engine.kmp.nodes.MappingNode
import it.krzeminski.snakeyaml.engine.kmp.nodes.Node
import it.krzeminski.snakeyaml.engine.kmp.nodes.NodeTuple
import it.krzeminski.snakeyaml.engine.kmp.nodes.ScalarNode
import it.krzeminski.snakeyaml.engine.kmp.nodes.SequenceNode
import it.krzeminski.snakeyaml.engine.kmp.nodes.Tag.Companion.MERGE

internal class MergeUtils(
    /**
     * Converts the specified [Node] into a [MappingNode].
     *
     * This function is designed to transform various types of [Node] into a [MappingNode],
     * enabling further processing such as merging of keys.
     *
     * @param Node The node to be transformed.
     * @return A [MappingNode] representation of the input [Node].
     */
    private val asMappingNode: (Node) -> MappingNode,
) {
    /**
     * Processes and resolves merge keys in a [MappingNode], merging resolved key/values into the node.
     *
     * Implements the YAML merge key feature by examining the nodes within the provided [node]
     * and merging keys from referenced by "merge key" map(s) into the current mapping as per the YAML
     * specification. Handling of duplicate keys is defined by the order of appearance in the mapping
     * node, with priority given to the keys defined in [node] and the earliest occurrences
     * in the merging ones.
     *
     * See also: [YAML Merge Key Specification](https://yaml.org/type/merge.html)
     *
     * @param node The MappingNode to process for merge keys.
     * @return A list of [NodeTuple] containing the merged keys and values.
     */
    fun flatten(node: MappingNode): List<NodeTuple> {
        var toProcess = node.value
        // MappingNode uses identity equality. Repeated references in one pass are valid.
        val expanded = hashSetOf(node)

        while (true) {
            val expandedNow = mutableSetOf<MappingNode>()
            val updated = ArrayList<NodeTuple>(toProcess.size)
            val keys = HashSet<String>(toProcess.size)
            val merges = ArrayList<NodeTuple>(2)

            for (tuple in toProcess) {
                val keyNode = tuple.keyNode
                if (keyNode.tag == MERGE) {
                    merges += tuple
                } else {
                    updated += tuple
                    if (keyNode is ScalarNode) {
                        keys += keyNode.value
                    }
                }
            }

            for (tuple in merges) {
                val value = tuple.valueNode
                val references = if (value is SequenceNode) value.value else listOf(value)
                for (ref in references) {
                    val mapping = asMappingNode(ref)
                    if (mapping in expanded) {
                        throw ComposerException("recursive merge is not supported", tuple.keyNode.startMark)
                    }
                    if (mapping.hasMergeTag) expandedNow += mapping
                    val (entries, newKeys) = filter(mapping.value, keys)
                    updated += entries
                    keys += newKeys
                }
            }
            if (expandedNow.isEmpty()) return updated
            expanded += expandedNow
            toProcess = updated
        }
    }

    private fun filter(mergables: List<NodeTuple>, filter: Set<String>): Pair<List<NodeTuple>, Set<String>> {
        val size = mergables.size
        val keys = HashSet<String>(size)
        val result = ArrayList<NodeTuple>(size)

        for (tuple in mergables) {
            val key = tuple.keyNode
            if (key is ScalarNode) {
                val nodeValue = key.value
                if (nodeValue !in filter) {
                    result += tuple
                    keys += nodeValue
                }
            } else {
                result += tuple
            }
        }

        return Pair(result, keys)
    }
}
