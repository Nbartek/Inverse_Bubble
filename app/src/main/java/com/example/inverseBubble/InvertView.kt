package com.example.inverseBubble

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

//nadpisuje metode by przyjmowała inne parametry, java nie ma default
//mamy a;q;d;l;s;z;default;default;default;default
//dostaniemy: a;q;d;l;s;z;a(kopia);q(kopia);d(kopia);l(kopia)
class InvertView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var normalBitmap: Bitmap? = null
    private var invertedBitmap: Bitmap? = null

    // pozycja kółka
    var circleX = 0f
    var circleY = 0f
    private val circleRadius = 250f

    private val path = Path() // kształt(przy rogach sie zmiena, środek nie przekracza granic z pliku głownego

    fun setBitmap(original: Bitmap) {
        // skalujemy bitmape do ekranu
        val scaled = Bitmap.createScaledBitmap(original, width, height, true)

        this.normalBitmap = scaled
        this.invertedBitmap = createInvertedBitmap(scaled)

        //kółko startuje na środku
        circleX = width / 2f
        circleY = height / 2f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (normalBitmap == null || invertedBitmap == null) return

        // rysujemy zwyky obraze
        canvas.drawBitmap(normalBitmap!!, 0f, 0f, null)

        // logka banki
        canvas.save()

        path.reset()
        path.addCircle(circleX, circleY, circleRadius, Path.Direction.CW)

        // canva ustawia zakres rysowania(w kółku)
        canvas.clipPath(path)

        // odwrocony obraz w środku
        canvas.drawBitmap(invertedBitmap!!, 0f, 0f, null)

        canvas.restore()
    }

    // do negatywu
    private fun createInvertedBitmap(src: Bitmap): Bitmap {
        val dest = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(dest)
        val paint = Paint()

        val matrix = floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )
        paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(matrix))
        canvas.drawBitmap(src, 0f, 0f, paint)
        return dest
    }
    //do pobrania obrazu
    fun getFinalBitmap(): Bitmap {

        //obraz do paisu
        val finalImage = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

        val canvas = Canvas(finalImage)
        //rosowanie kropki na obrazie
        this.draw(canvas)

        return finalImage
    }
}