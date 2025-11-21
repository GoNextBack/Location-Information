package com.example.locationinformation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.locationinformation.ui.theme.LocationInformationTheme
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LocationInformationTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    LocationPermissionGate()
                }
            }
        }
    }
}

@Composable
private fun LocationPermissionGate() {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            launcher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    LocationMapScreen(
        hasPermission = hasPermission,
        onRequestPermission = { launcher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
    )
}

@SuppressLint("MissingPermission")
@Composable
private fun LocationMapScreen(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fusedLocationClient = remember { LocationServices.getFusedLocationProviderClient(context) }
    val geocoder = remember { Geocoder(context, Locale.getDefault()) }
    var userLocation by remember { mutableStateOf<LatLng?>(null) }
    var addressText by remember { mutableStateOf("Waiting for location...") }
    var isLoading by remember { mutableStateOf(false) }
    val customMarkers = remember { mutableStateListOf<CustomMarker>() }
    val scope = rememberCoroutineScope()
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(DEFAULT_CAMERA_TARGET, 4f)
    }

    suspend fun loadLocation() {
        if (!hasPermission) return
        isLoading = true
        val latest = fusedLocationClient.awaitUserLocation()
        isLoading = false
        if (latest != null) {
            val latLng = LatLng(latest.latitude, latest.longitude)
            userLocation = latLng
            addressText = reverseGeocode(context, geocoder, latLng)
        } else {
            addressText = "Unable to fetch current location"
        }
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            loadLocation()
        } else {
            addressText = "Grant location permission to see location info"
        }
    }

    LaunchedEffect(userLocation) {
        userLocation?.let { target ->
            cameraPositionState.animate(CameraUpdateFactory.newLatLngZoom(target, DEFAULT_ZOOM))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            properties = MapProperties(isMyLocationEnabled = hasPermission),
            uiSettings = MapUiSettings(myLocationButtonEnabled = false),
            onMapClick = { latLng ->
                customMarkers += CustomMarker(
                    id = System.currentTimeMillis(),
                    position = latLng
                )
            }
        ) {
            userLocation?.let { latLng ->
                Marker(
                    state = MarkerState(latLng),
                    title = "Current location",
                    snippet = addressText
                )
            }
            customMarkers.forEach { marker ->
                Marker(
                    state = MarkerState(marker.position),
                    title = "Custom marker ${marker.id}",
                    snippet = String.format(
                        Locale.getDefault(),
                        "%.5f, %.5f",
                        marker.position.latitude,
                        marker.position.longitude
                    )
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(16.dp)
                .background(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(16.dp)
        ) {
            Text(
                text = userLocation?.let {
                    String.format(
                        Locale.getDefault(),
                        "Lat %.5f / Lon %.5f",
                        it.latitude,
                        it.longitude
                    )
                } ?: "Unknown coordinates",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = addressText,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (!hasPermission) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onRequestPermission) {
                    Text(text = "Grant permission")
                }
            }
        }

        FloatingActionButton(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            onClick = {
                if (hasPermission) {
                    scope.launch { loadLocation() }
                } else {
                    onRequestPermission()
                }
            }
        ) {
            Text(text = "Locate")
        }

        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(56.dp)
            )
        }
    }
}

private data class CustomMarker(
    val id: Long,
    val position: LatLng
)

private suspend fun reverseGeocode(
    context: Context,
    geocoder: Geocoder,
    latLng: LatLng
): String = withContext(Dispatchers.IO) {
    if (!Geocoder.isPresent()) {
        return@withContext "Reverse geocoding unavailable"
    }
    try {
        @Suppress("DEPRECATION")
        val results = geocoder.getFromLocation(latLng.latitude, latLng.longitude, 1)
        val address = results?.firstOrNull()
        address?.getAddressLine(0)
            ?: String.format(
                Locale.getDefault(),
                "%.5f, %.5f",
                latLng.latitude,
                latLng.longitude
            )
    } catch (io: IOException) {
        "Unable to resolve address"
    }
}

@SuppressLint("MissingPermission")
private suspend fun FusedLocationProviderClient.awaitUserLocation(): Location? {
    val tokenSource = CancellationTokenSource()
    val current = getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
        .awaitOrNull { tokenSource.cancel() }
    tokenSource.cancel()
    return current ?: lastLocation.awaitOrNull()
}

private suspend fun <T> Task<T>.awaitOrNull(onCancel: (() -> Unit)? = null): T? =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result ->
            if (continuation.isActive) {
                continuation.resume(result)
            }
        }
        addOnFailureListener {
            if (continuation.isActive) {
                continuation.resume(null)
            }
        }
        addOnCanceledListener {
            if (continuation.isActive) {
                continuation.resume(null)
            }
        }
        continuation.invokeOnCancellation {
            onCancel?.invoke()
        }
    }

private val DEFAULT_CAMERA_TARGET = LatLng(39.9042, 116.4074)
private const val DEFAULT_ZOOM = 15f
