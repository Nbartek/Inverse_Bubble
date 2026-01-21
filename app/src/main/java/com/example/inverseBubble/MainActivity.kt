package com.example.inverseBubble

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.ImageCapture
import androidx.core.content.ContextCompat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.core.Preview
import androidx.camera.core.CameraSelector
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import com.example.inverseBubble.databinding.ActivityMainBinding
import java.nio.ByteBuffer
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.view.View
import java.io.OutputStream

typealias LumaListener = (luma: Double) -> Unit

class MainActivity : AppCompatActivity(), SensorEventListener {
    private lateinit var viewBinding: ActivityMainBinding

    private var imageCapture: ImageCapture? = null
    private lateinit var magicView: InvertView
    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null
    private var isViewingPhoto = false

    //nowy wątek dla aparatu -zmienna
    private lateinit var cameraExecutor: ExecutorService

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewBinding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(viewBinding.root)

        // pozyskanie uprawnień
        if (allPermissionsGranted()) {
            startCamera()
        } else {
            requestPermissions()
        }

        magicView = findViewById(R.id.magicView)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)


        //listener na przycisk
        viewBinding.imageCaptureButton.setOnClickListener { takePhoto() }

        //watek aparatu inicjalizacja
        cameraExecutor = Executors.newSingleThreadExecutor()

        viewBinding.imageCaptureButton.setOnClickListener {
            if (isViewingPhoto) {
                // zapisz
                saveImageAndReset()
            } else {
                // wejdz w banke
                takePhoto()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        accelerometer?.also { sensor ->
            sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

   override  fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !isViewingPhoto) return

        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {

            //sensor wykrywa odchylenie i zmiena wartości x i y około{0 do 10}
            val xTilt = event.values[0]
            val yTilt = event.values[1]

            //konwersja z koordynatów przechyłu na ekranowe
            magicView.circleX -= xTilt * 15f
            magicView.circleY += yTilt * 15f

            //granice by tryzmac kółko w ekranie
            if (magicView.circleX < 0) magicView.circleX = 0f
            if (magicView.circleX > magicView.width) magicView.circleX = magicView.width.toFloat()
            if (magicView.circleY < 0) magicView.circleY = 0f
            if (magicView.circleY > magicView.height) magicView.circleY = magicView.height.toFloat()

            magicView.invalidate() // ponowne rysowanie
        }
    }

    //musimy zaimplementować, nawet jak nie używamy
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun takePhoto() {
        val imageCapture = imageCapture ?: return

        imageCapture.takePicture(
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onError(exc: ImageCaptureException) {
                    Log.e(TAG, "Photo capture failed: ${exc.message}", exc)
                }

                override fun onCaptureSuccess(image: ImageProxy) {
                    // Na bitmape
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

                    // gdyby trzeba obrocic
                    val rotationDegrees = image.imageInfo.rotationDegrees
                    if (rotationDegrees != 0) {
                        val matrix = Matrix()
                        matrix.postRotate(rotationDegrees.toFloat())
                        bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                    }

                    image.close()

//                    wchodzimy w tryb inversji
                    isViewingPhoto = true


                    viewBinding.viewFinder.visibility = View.GONE
                    magicView.visibility = View.VISIBLE
                    viewBinding.imageCaptureButton.text = getString(R.string.save_photo)

                    magicView.post {
                        magicView.setBitmap(bitmap)
                    }

                }

            }
        )
    }


    private fun saveImageAndReset() {
        val finalBitmap = magicView.getFinalBitmap()

//        zapis do galerii
        saveBitmapToGallery(finalBitmap)

        isViewingPhoto = false

        magicView.visibility = View.GONE
        viewBinding.viewFinder.visibility = View.VISIBLE
        viewBinding.imageCaptureButton.text = getString(R.string.take_photo)

        isViewingPhoto = false

        viewBinding.imageCaptureButton.text = getString(R.string.save_photo)

        Toast.makeText(this, getString(R.string.saved_photo), Toast.LENGTH_SHORT).show()
    }

    private fun saveBitmapToGallery(bitmap: Bitmap) {

        val filename = "IB_${System.currentTimeMillis()}.jpg"

        //szczegóły pliku
        val contentValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) {
                // dal adnordi 10+
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/InversedCamera")
            }
        }

//        pobierz adres pliku
        val resolver = applicationContext.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)

        try {
            uri?.let {
                val outputStream: OutputStream? = resolver.openOutputStream(it)
                if (outputStream != null) {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 100, outputStream)
                    outputStream.close()
//                    Toast.makeText(this, getString(R.string.saved_photo), Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Failed to save: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            // łączy cykl zycia kamery z aplikacja
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()

            // Preview
            val preview = Preview.Builder()
                .build()
                .also {
                    it.setSurfaceProvider(viewBinding.viewFinder.surfaceProvider)
                }
            imageCapture = ImageCapture.Builder().build()
            val imageAnalyzer = ImageAnalysis.Builder()
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor, LuminosityAnalyzer { luma ->
                        Log.d(TAG, "Average luminosity: $luma")
                    })
                }



            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                // doblokowywujemy kaere(na wszelki wypadek)
                cameraProvider.unbindAll()


                cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview,imageCapture, imageAnalyzer)

            } catch(exc: Exception) {
                Log.e(TAG, "Use case binding failed", exc)
            }

        }, ContextCompat.getMainExecutor(this))
    }


    private fun requestPermissions() {
        activityResultLauncher.launch(REQUIRED_PERMISSIONS)

    }

    private fun allPermissionsGranted() = REQUIRED_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(
            baseContext, it) == PackageManager.PERMISSION_GRANTED
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }

    companion object {
        private const val TAG = "CameraXApp"
        private const val FILENAME_FORMAT = "yyyy-MM-dd-HH-mm-ss-SSS"
        private val REQUIRED_PERMISSIONS =
            mutableListOf (
                Manifest.permission.CAMERA,
//                Manifest.permission.
            ).apply {
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                    add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }.toTypedArray()
    }
    private val activityResultLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions())
        { permissions ->
            // pozwelania sukces/brak sukcesu
            var permissionGranted = true
            permissions.entries.forEach {
                if (it.key in REQUIRED_PERMISSIONS && it.value == false)
                    permissionGranted = false
            }
            if (!permissionGranted) {
                Toast.makeText(baseContext,
                    "Permission request denied",
                    Toast.LENGTH_SHORT).show()
            } else {
                startCamera()
            }
        }
    private class LuminosityAnalyzer(private val listener: LumaListener) : ImageAnalysis.Analyzer {
        //do oswetlenia
        private fun ByteBuffer.toByteArray(): ByteArray {
            rewind()    // Rewind the buffer to zero
            val data = ByteArray(remaining())
            get(data)   // Copy the buffer into a byte array
            return data // Return the byte array
        }

        override fun analyze(image: ImageProxy) {

            val buffer = image.planes[0].buffer
            val data = buffer.toByteArray()
            val pixels = data.map { it.toInt() and 0xFF }
            val luma = pixels.average()

            listener(luma)

            image.close()
        }
    }

}
