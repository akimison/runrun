package com.langqi.fakegps.core

import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex

/**
 * 高德栅格底图（GCJ-02 火星坐标）。
 * 国内直连、无需 API Key。因为坐标系是 GCJ-02，本应用的 WGS-84 路线点在画到地图上之前
 * 必须经 CoordTransform 转一次，否则会偏几百米。
 */
class AMapTileSource : OnlineTileSourceBase(
    "AMapRoad",
    3,
    18,
    256,
    ".png",
    arrayOf("https://webrd01.is.autonavi.com/appmaptile")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val server = ((x + y) % 4) + 1
        return "https://webrd0" + server + ".is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=" +
            x + "&y=" + y + "&z=" + z
    }
}
