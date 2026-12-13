package com.mapconductor.mappls.raster

import com.mapconductor.core.raster.RasterLayerController
import com.mapconductor.core.raster.RasterLayerManager
import com.mapconductor.core.raster.RasterLayerManagerInterface
import com.mapconductor.core.raster.RasterLayerState
import java.util.concurrent.ConcurrentHashMap

class MapplsRasterLayerController(
    rasterLayerManager: RasterLayerManagerInterface<MapplsRasterLayerHandle> = RasterLayerManager(),
    renderer: MapplsRasterLayerOverlayRenderer,
) : RasterLayerController<MapplsRasterLayerHandle>(rasterLayerManager, renderer) {
    /**
     * [upsert] で載せたレイヤ（マーカータイル、`mountRasterLayer`）。
     *
     * 規則は登録元ごとに 1 組で、[add] は渡された一式で置き換える。アプリのレイヤだけで
     * 置き換えると upsert 側のレイヤのヘッダが消えるので、ここに覚えておいて毎回足す。
     * ios-sdk の `upserted` と同じ。
     */
    private val upserted = ConcurrentHashMap<String, RasterLayerState>()

    /**
     * ヘッダはレイヤを足す**前に**登録する。あとからだと最初のタイル要求が
     * ヘッダ無しで飛び、認証が要るサーバでは初回だけ 401 になる。
     */
    override suspend fun add(data: List<RasterLayerState>) {
        applyHeaders(data)
        super.add(data)
    }

    override suspend fun update(state: RasterLayerState) {
        applyHeaders(appStates().map { if (it.id == state.id) state else it })
        super.update(state)
    }

    override suspend fun upsert(state: RasterLayerState) {
        upserted[state.id] = state
        applyHeaders(appStates())
        super.upsert(state)
    }

    override suspend fun removeById(id: String) {
        super.removeById(id)
        upserted.remove(id)
        applyHeaders(appStates())
    }

    override suspend fun clear() {
        upserted.clear()
        MapplsRasterHeaderInjector.remove(this)
        super.clear()
    }

    override fun destroy() {
        upserted.clear()
        MapplsRasterHeaderInjector.remove(this)
        super.destroy()
    }

    /** いま載っているアプリ側（[add] で渡された）のレイヤ。 */
    private fun appStates(): List<RasterLayerState> =
        rasterLayerManager
            .allEntities()
            .map { it.state }
            .filter { !upserted.containsKey(it.id) }

    /** アプリ側の一式に upsert 側を足して登録する。 */
    private fun applyHeaders(app: List<RasterLayerState>) {
        val ids = app.mapTo(mutableSetOf()) { it.id }
        MapplsRasterHeaderInjector.apply(app + upserted.values.filter { it.id !in ids }, this)
    }
}
