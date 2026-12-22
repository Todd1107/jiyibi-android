package com.example.accounting_app

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot

// Performed only inside the isolated OCR process, after EXIF rotation.
object DocumentImage {
    fun correct(input: Bitmap, camera: Boolean): Bitmap {
        val owned = mutableListOf<Mat>()
        fun <T : Mat> T.owned(): T = also { owned.add(it) }
        val contours = mutableListOf<MatOfPoint>()
        try {
            val rgba = Mat().owned()
            Utils.bitmapToMat(input, rgba)
            val gray = Mat().owned()
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            val edges = Mat().owned()
            Imgproc.GaussianBlur(gray, edges, Size(5.0, 5.0), 0.0)
            Imgproc.Canny(edges, edges, 50.0, 150.0)
            Imgproc.findContours(edges, contours, Mat().owned(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            val area = input.width.toDouble() * input.height
            val corners = contours.filter { Imgproc.contourArea(it) in (area * .24)..(area * .98) }
                .sortedByDescending { Imgproc.contourArea(it) }.take(6).firstNotNullOfOrNull { contour ->
                    val poly = MatOfPoint2f(*contour.toArray()).owned()
                    val approx = MatOfPoint2f().owned()
                    Imgproc.approxPolyDP(poly, approx, .02 * Imgproc.arcLength(poly, true), true)
                    approx.toArray().takeIf { it.size == 4 && Imgproc.isContourConvex(MatOfPoint(*it).owned()) }
                }
            var page = gray
            if (corners != null) {
                val a = corners.minBy { it.x + it.y }
                val b = corners.maxBy { it.x - it.y }
                val c = corners.maxBy { it.x + it.y }
                val d = corners.minBy { it.x - it.y }
                fun dist(p: Point, q: Point) = hypot(p.x - q.x, p.y - q.y)
                val width = maxOf(dist(a,b), dist(c,d))
                val height = maxOf(dist(a,d), dist(b,c))
                if (setOf(a,b,c,d).size == 4 && minOf(width,height) >= 128) {
                    val from = MatOfPoint2f(a,b,c,d).owned()
                    val to = MatOfPoint2f(Point(), Point(width,0.0), Point(width,height), Point(0.0,height)).owned()
                    page = Mat().owned()
                    Imgproc.warpPerspective(gray, page, Imgproc.getPerspectiveTransform(from,to).owned(), Size(width,height))
                }
            }
            if (page === gray && !camera) return input
            val enhanced = Mat().owned()
            Core.normalize(page, enhanced, 0.0, 255.0, Core.NORM_MINMAX)
            return Bitmap.createBitmap(page.cols(), page.rows(), Bitmap.Config.ARGB_8888).also {
                Utils.matToBitmap(enhanced, it)
            }
        } finally {
            contours.forEach { it.release() }
            owned.forEach { it.release() }
        }
    }
}
