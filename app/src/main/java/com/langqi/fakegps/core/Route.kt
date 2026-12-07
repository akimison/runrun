package com.langqi.fakegps.core

import kotlin.math.abs

/**
 * 一条路线：有序的地理点 + 累计里程前缀，用于按"已跑位移"取插值坐标。
 * 所有距离单位都是米。
 */
class Route(val points: List<GeoPoint>) {

    /** 每个顶点对应的累计里程，长度与 points 相同。 */
    val cumulative: DoubleArray = DoubleArray(points.size)

    /** 路线总长度（米）。 */
    val totalMeters: Double

    init {
        var acc = 0.0
        for (i in 1 until points.size) {
            acc += distanceMeters(points[i - 1], points[i])
            cumulative[i] = acc
        }
        totalMeters = acc
    }

    val isEmpty: Boolean get() = points.size < 2
    val start: GeoPoint get() = points.first()

    /** 取位移 s（米，自动对总长取模）处的坐标。 */
    fun pointAt(s: Double): GeoPoint {
        if (points.isEmpty()) return GeoPoint(0.0, 0.0)
        if (points.size == 1) return points[0]
        val d = ((s % totalMeters) + totalMeters) % totalMeters
        // 二分查找所在线段
        var lo = 1
        var hi = points.size - 1
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (cumulative[mid] < d) lo = mid + 1 else hi = mid
        }
        val i = lo
        val segStart = cumulative[i - 1]
        val segLen = cumulative[i] - segStart
        val t = if (segLen <= 0.0) 0.0 else (d - segStart) / segLen
        val a = points[i - 1]
        val b = points[i]
        return GeoPoint(lerp(a.lat, b.lat, t), lerp(a.lon, b.lon, t))
    }

    /** 取位移 s 处的行进方向方位角。 */
    fun bearingAt(s: Double): Float {
        if (points.size < 2) return 0f
        val d = ((s % totalMeters) + totalMeters) % totalMeters
        var lo = 1
        var hi = points.size - 1
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (cumulative[mid] < d) lo = mid + 1 else hi = mid
        }
        val i = lo
        return bearingDegrees(points[i - 1], points[i])
    }


    /**
     * 把任意坐标投影到路线折线上，返回最近点的累计里程（米）。
     * 用于"位置回正"：检测当前点并拉回路线。
     */
    fun nearestDistance(p: GeoPoint): Double {
        if (points.size < 2) return 0.0
        val latScale = 111320.0
        val lonScale = 111320.0 * kotlin.math.cos(Math.toRadians(p.lat))
        var best = 0.0
        var bestSq = Double.MAX_VALUE
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val ax = (a.lon - p.lon) * lonScale
            val ay = (a.lat - p.lat) * latScale
            val bx = (b.lon - p.lon) * lonScale
            val by = (b.lat - p.lat) * latScale
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            var t = 0.0
            if (len2 > 1e-9) t = (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val qx = ax + t * dx
            val qy = ay + t * dy
            val d2 = qx * qx + qy * qy
            if (d2 < bestSq) {
                bestSq = d2
                best = cumulative[i - 1] + t * (cumulative[i] - cumulative[i - 1])
            }
        }
        return best
    }

    /** 距最近顶点的平滑权重（0=正好在顶点，1=离开顶点足够远）。用来让随机曲线仍落在途经点上。 */
    fun vertexTaper(s: Double, radius: Double = 8.0): Double {
        if (points.size < 2) return 0.0
        var d = Math.min(Math.abs(s), Math.abs(totalMeters - s))
        for (c in cumulative) d = Math.min(d, Math.abs(s - c))
        val t = (d / radius).coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
    }

    companion object {
        /** 从 KML 文本解析出路线（取第一个 <coordinates> 块，格式 lon,lat[,alt]）。 */
        fun fromKml(kml: String): Route {
            val block = Regex("<coordinates>(.*?)</coordinates>", RegexOption.DOT_MATCHES_ALL)
                .find(kml)?.groupValues?.get(1) ?: return Route(emptyList())
            val pts = ArrayList<GeoPoint>()
            for (token in block.trim().split(Regex("\\s+"))) {
                val parts = token.split(",")
                if (parts.size >= 2) {
                    val lon = parts[0].toDouble()
                    val lat = parts[1].toDouble()
                    pts.add(GeoPoint(lat, lon))
                }
            }
            return Route(pts)
        }
    }
}
