package com.example.walktracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.walktracker.TrackPoint
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.ScaleBarOverlay
/**
 * Draws the walked route.
 *  - While tracking: follows the latest point.
 *  - When finished (fitWholeRoute = true): zooms to show the entire route.
 */
@Composable
fun RouteMap(points: List<TrackPoint>, fitWholeRoute: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(18.0)
        }
    }

    DisposableEffect(Unit) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }

    var mapRotation by remember { mutableFloatStateOf(0f) }

    Box(modifier) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize().clipToBounds(),
        update = { map ->
            map.overlays.clear()
            if (points.isEmpty()) return@AndroidView

            val geo = points.map { GeoPoint(it.lat, it.lon) }

            val line = Polyline(map).apply {
                setPoints(geo)
                outlinePaint.color = 0xFF1E88E5.toInt()
                outlinePaint.strokeWidth = 12f
                outlinePaint.isAntiAlias = true
            }
            map.overlays.add(line)
            map.overlays.add(ScaleBarOverlay(map).apply {
                setAlignBottom(true)
                setScaleBarOffset(24, 24)
            })

            map.overlays.add(Marker(map).apply {
                position = geo.first()
                title = "Start"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
            if (fitWholeRoute && geo.size > 1) {
                map.overlays.add(Marker(map).apply {
                    position = geo.last()
                    title = "Finish"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                })
            }

            val moveCamera = {
                if (fitWholeRoute && geo.size > 1) {
                    map.mapOrientation = 0f   // north-up for the summary
                    mapRotation = 0f
                    val box = BoundingBox.fromGeoPoints(geo).increaseByScale(1.3f)
                    map.zoomToBoundingBox(box, false)
                } else {
                    // Rotate so the walking direction points to the top of the phone
                    headingOf(geo)?.let {
                        map.mapOrientation = -it
                        mapRotation = -it
                    }
                    map.controller.setCenter(geo.last())
                }
            }
            // zoomToBoundingBox needs the view to have a size
            if (map.isLayoutOccurred) moveCamera()
            else map.addOnFirstLayoutListener { _, _, _, _, _ -> moveCamera() }

            map.invalidate()
        }
        )
        NorthArrow(
            rotation = mapRotation,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
        )
    }
}

@Composable
private fun NorthArrow(rotation: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(44.dp)
            .background(Color.White.copy(alpha = 0.9f), CircleShape)
            .rotate(rotation),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("N", color = Color(0xFFD32F2F), fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 13.sp)
            Text("▲", color = Color(0xFFD32F2F), fontSize = 14.sp, lineHeight = 14.sp)
        }
    }
}
/** Walking direction in degrees (0 = north), from a point ~10 m back to the latest point. */
private fun headingOf(geo: List<GeoPoint>): Float? {
    if (geo.size < 2) return null
    val last = geo.last()
    for (i in geo.size - 2 downTo 0) {
        if (geo[i].distanceToAsDouble(last) >= 10.0) {
            return geo[i].bearingTo(last).toFloat()
        }
    }
    return null
}