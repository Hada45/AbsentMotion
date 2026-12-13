package app.absentmotion.model

import kotlin.math.min

data class ProjectMediaSlot(
    val uri: String,
    val isVideo: Boolean,
    val clipCount: Int,
    val firstLabel: String,
    val startMs: Int,
    val endMs: Int,
)

private fun XmlNode.collectMediaLayers(offset: Int = 0): Sequence<Pair<XmlNode, Int>> =
    children.asSequence().filter { it.name in Scene.LAYER_TAGS }.flatMap { layerNode ->
        val inner = layerNode.child("scene")?.collectMediaLayers(offset + (layerNode["startTime"]?.toIntOrNull() ?: 0)) ?: emptySequence()
        sequenceOf(layerNode to offset) + inner
    }

private fun XmlNode.mapAllLayers(change: (XmlNode) -> XmlNode): XmlNode = copy(
    children = children.map { child ->
        if (child.name !in Scene.LAYER_TAGS) child
        else change(child).let { updated ->
            updated.child("scene")?.let { nested -> updated.withChild("scene", nested.mapAllLayers(change)) } ?: updated
        }
    },
)

fun Scene.projectMediaSlots(): List<ProjectMediaSlot> =
    node.collectMediaLayers()
        .filter { (layerNode, _) -> layerNode["fillType"] == "media" && (layerNode["fillImage"] ?: layerNode["fillVideo"]) != null }
        .sortedWith(compareBy({ (n, at) -> (n["startTime"]?.toIntOrNull() ?: 0) + at }, { (n, at) -> (n["endTime"]?.toIntOrNull() ?: 0) + at }))
        .groupBy { (layerNode, _) -> layerNode["fillImage"] ?: layerNode["fillVideo"]!! }
        .map { (uri, entries) ->
            val firstNode = entries.first().first
            val firstLayer = Layer(firstNode)
            val label = firstLayer.label.ifBlank { uri.substringAfterLast('/').substringBefore('?') }.ifBlank { "Media" }
            ProjectMediaSlot(
                uri = uri,
                isVideo = firstNode["fillImage"] == null,
                clipCount = entries.size,
                firstLabel = label,
                startMs = entries.minOf { (n, at) -> (n["startTime"]?.toIntOrNull() ?: 0) + at },
                endMs = entries.maxOf { (n, at) -> (n["endTime"]?.toIntOrNull() ?: 0) + at },
            )
        }

fun Scene.replaceMediaSlot(oldUri: String, newMedia: MediaDeclaration): Scene {
    val isVideo = newMedia.type.startsWith("video/")
    val durationMs = (newMedia.duration / 1000L).toInt().coerceAtLeast(1)
    val updatedNode = node.mapAllLayers { layerNode ->
        if (layerNode["fillType"] != "media" || (layerNode["fillImage"] ?: layerNode["fillVideo"]) != oldUri) {
            layerNode
        } else {
            var next = layerNode
                .with("fillImage", newMedia.uri.takeUnless { isVideo })
                .with("fillVideo", newMedia.uri.takeIf { isVideo })
            if (!isVideo) {
                next = next.with("inTime", null)
                    .with("outTime", null)
                    .with("speed", null)
                    .with("loop", null)
                    .withChild("speedMap", null)
            } else {
                val span = ((layerNode["endTime"]?.toIntOrNull() ?: 0) - (layerNode["startTime"]?.toIntOrNull() ?: 0)).coerceAtLeast(1)
                val curIn = (layerNode["inTime"]?.toIntOrNull() ?: 0).coerceIn(0, (durationMs - 1).coerceAtLeast(0))
                val targetOut = layerNode["outTime"]?.toIntOrNull() ?: (curIn + span)
                val clampedOut = min(targetOut.coerceAtLeast(curIn + 1), durationMs)
                next = next.with("inTime", curIn.takeIf { it > 0 }?.toString())
                    .with("outTime", clampedOut.toString())
            }
            next
        }
    }
    var result = Scene(updatedNode).withMedia(newMedia)
    if (oldUri != newMedia.uri && oldUri !in result.node.mediaUris()) {
        result = Scene(result.node.copy(children = result.node.children.filterNot { it.name == "media" && it["uri"] == oldUri }))
    }
    return result
}
