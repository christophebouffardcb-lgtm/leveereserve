package com.example.fieldapp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.fieldapp.data.DeviceRepository
import com.example.fieldapp.data.ReserveImporter
import com.example.fieldapp.data.ReserveStatus
import com.example.fieldapp.databinding.ActivityMainBinding
import com.example.fieldapp.drive.DriveUploader
import com.example.fieldapp.geo.GeofenceHelper
import com.example.fieldapp.ui.DeviceAdapter
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var binding: ActivityMainBinding
    private lateinit var geofenceHelper: GeofenceHelper
    private lateinit var repository: DeviceRepository
    private lateinit var driveUploader: DriveUploader
    private lateinit var importer: ReserveImporter
    private val adapter = DeviceAdapter { appareil, statut -> onStatusSelected(appareil, statut) }
    private var googleMap: GoogleMap? = null
    private var appareils: List<com.example.fieldapp.data.Appareil> = emptyList()

    private val foregroundPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) requestBackgroundLocation() else toast("Permissions localisation requises")
    }

    private val backgroundPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { startLocationAndData() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        geofenceHelper = GeofenceHelper(this)
        repository = DeviceRepository()
        driveUploader = DriveUploader(this)
        importer = ReserveImporter(driveUploader, repository)

        binding.recyclerView.adapter = adapter
        (supportFragmentManager.findFragmentById(R.id.map) as SupportMapFragment).getMapAsync(this)

        binding.btnImport.setOnClickListener { importReserves() }
        binding.btnExportCsv.setOnClickListener { export { driveUploader.exportCsv(appareils) } }
        binding.btnExportPdf.setOnClickListener { export { driveUploader.exportPdf(appareils) } }
        binding.btnConnexion.setOnClickListener { signInGoogle() }

        checkPermissions()
    }

    private fun checkPermissions() {
        val needed = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) requestBackgroundLocation() else foregroundPermissionLauncher.launch(missing.toTypedArray())
    }

    private fun requestBackgroundLocation() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            startLocationAndData()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startLocationAndData()
        } else {
            backgroundPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    private fun startLocationAndData() {
        lifecycleScope.launch {
            try {
                val location = LocationServices.getFusedLocationProviderClient(this@MainActivity)
                    .lastLocation.await()
                location?.let {
                    googleMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 14f))
                }
            } catch (e: Exception) {
                toast("Localisation indisponible")
            }
        }
        lifecycleScope.launch {
            repository.observeAppareils().collectLatest { list ->
                appareils = list
                adapter.submitList(list)
                googleMap?.let { map -> renderMarkers(map, list) }
                geofenceHelper.refreshGeofences(list)
            }
        }
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        renderMarkers(map, appareils)
    }

    private fun renderMarkers(map: GoogleMap, list: List<com.example.fieldapp.data.Appareil>) {
        map.clear()
        list.forEach { a ->
            map.addMarker(
                MarkerOptions()
                    .position(LatLng(a.latitude, a.longitude))
                    .title("${a.nom} — ${a.reserveStatus.label}")
            )
        }
    }

    private fun onStatusSelected(appareil: com.example.fieldapp.data.Appareil, statut: ReserveStatus) {
        lifecycleScope.launch {
            try {
                repository.updateStatut(appareil.id, statut, technicien = "moi", index = appareil.indexCompteur, commentaire = appareil.commentaire)
                toast("Statut mis à jour : ${statut.label}")
            } catch (e: Exception) {
                toast("Erreur mise à jour : ${e.message}")
            }
        }
    }

    private fun signInGoogle() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope("https://www.googleapis.com/auth/drive"))
            .build()
        val client = GoogleSignIn.getClient(this, gso)
        startActivityForResult(client.signInIntent, RC_SIGN_IN)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == RC_SIGN_IN) toast("Connexion Google effectuée")
    }

    private fun importReserves() {
        lifecycleScope.launch {
            try {
                val count = importer.importDepuisDepot()
                toast("$count réserves importées depuis le dossier dépôt")
            } catch (e: Exception) {
                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle("Import impossible")
                    .setMessage(e.message)
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
    }

    private fun export(action: suspend () -> String) {
        if (appareils.isEmpty()) { toast("Aucun appareil à exporter"); return }
        lifecycleScope.launch {
            try {
                val fileId = action()
                toast("Exporté vers Google Drive (fichier $fileId)")
            } catch (e: Exception) {
                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle("Export impossible")
                    .setMessage(e.message)
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        private const val RC_SIGN_IN = 1002
    }
}
