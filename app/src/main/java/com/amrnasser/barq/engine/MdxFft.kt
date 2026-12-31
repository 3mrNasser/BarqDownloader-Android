package com.amrnasser.barq.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * محرك FFT سريع ودقيق لـ n_fft = 6144 (3 * 2048) أو أي n_fft من الصورة 3 * 2^k أو 2^k.
 * يُستخدم في STFT و ISTFT لموديلات UVR-MDX-NET (Voc_FT و Kim_Vocal_2) بدون تخصيص ذاكرة داخل الحلقات.
 */
class MdxFft(val nFft: Int) {
    private val hasFactor3: Boolean = (nFft % 3 == 0) && isPowerOfTwo(nFft / 3)
    private val m: Int = if (hasFactor3) nFft / 3 else nFft

    private val bitRev = IntArray(m)
    private val cosM = FloatArray(m / 2)
    private val sinM = FloatArray(m / 2)

    private val w1r = FloatArray(m)
    private val w1i = FloatArray(m)
    private val w2r = FloatArray(m)
    private val w2i = FloatArray(m)

    // مصفوفات عمل قابلة لإعادة الاستخدام لتقليل الضغط على GC في أندرويد
    private val a0r = FloatArray(m)
    private val a0i = FloatArray(m)
    private val a1r = FloatArray(m)
    private val a1i = FloatArray(m)
    private val a2r = FloatArray(m)
    private val a2i = FloatArray(m)

    val hannWindow = FloatArray(nFft)
    val hannWindowSq = FloatArray(nFft)

    init {
        require(hasFactor3 || isPowerOfTwo(nFft)) { "Unsupported nFft=$nFft (must be 2^k or 3*2^k)" }

        val bits = Integer.numberOfTrailingZeros(m)
        for (i in 0 until m) {
            bitRev[i] = Integer.reverse(i) ushr (32 - bits)
        }
        val twoPiOverM = 2.0 * PI / m
        for (k in 0 until m / 2) {
            val angle = -twoPiOverM * k
            cosM[k] = cos(angle).toFloat()
            sinM[k] = sin(angle).toFloat()
        }

        if (hasFactor3) {
            val twoPiOverN = 2.0 * PI / nFft
            for (k in 0 until m) {
                val ang1 = -twoPiOverN * k
                val ang2 = -twoPiOverN * (2 * k)
                w1r[k] = cos(ang1).toFloat()
                w1i[k] = sin(ang1).toFloat()
                w2r[k] = cos(ang2).toFloat()
                w2i[k] = sin(ang2).toFloat()
            }
        }

        // Periodic Hann Window (مطابقة لـ torch.hann_window(n_fft, periodic=True))
        val twoPiOverN = 2.0 * PI / nFft
        for (i in 0 until nFft) {
            val w = (0.5 * (1.0 - cos(twoPiOverN * i))).toFloat()
            hannWindow[i] = w
            hannWindowSq[i] = w * w
        }
    }

    fun fft(re: FloatArray, im: FloatArray) {
        if (!hasFactor3) {
            fftPow2(re, im)
            return
        }
        val mLen = m
        var idx = 0
        for (i in 0 until mLen) {
            a0r[i] = re[idx]; a0i[i] = im[idx]
            a1r[i] = re[idx + 1]; a1i[i] = im[idx + 1]
            a2r[i] = re[idx + 2]; a2i[i] = im[idx + 2]
            idx += 3
        }

        fftPow2(a0r, a0i)
        fftPow2(a1r, a1i)
        fftPow2(a2r, a2i)

        val sqrt3Half = 0.8660254f
        val m2 = mLen shl 1
        for (k in 0 until mLen) {
            val t0r = a0r[k]
            val t0i = a0i[k]

            val a1rk = a1r[k]; val a1ik = a1i[k]
            val t1r = a1rk * w1r[k] - a1ik * w1i[k]
            val t1i = a1rk * w1i[k] + a1ik * w1r[k]

            val a2rk = a2r[k]; val a2ik = a2i[k]
            val t2r = a2rk * w2r[k] - a2ik * w2i[k]
            val t2i = a2rk * w2i[k] + a2ik * w2r[k]

            val sum12r = t1r + t2r
            val sum12i = t1i + t2i
            val diff12r = t1r - t2r
            val diff12i = t1i - t2i

            re[k] = t0r + sum12r
            im[k] = t0i + sum12i

            val midR = t0r - 0.5f * sum12r
            val midI = t0i - 0.5f * sum12i
            val rotR = sqrt3Half * diff12i
            val rotI = sqrt3Half * diff12r

            re[k + mLen] = midR + rotR
            im[k + mLen] = midI - rotI

            re[k + m2] = midR - rotR
            im[k + m2] = midI + rotI
        }
    }

    fun ifft(re: FloatArray, im: FloatArray) {
        val n = nFft
        for (i in 0 until n) im[i] = -im[i]
        fft(re, im)
        val invN = 1.0f / n
        for (i in 0 until n) {
            re[i] *= invN
            im[i] = -im[i] * invN
        }
    }

    private fun fftPow2(re: FloatArray, im: FloatArray) {
        val n = m
        for (i in 0 until n) {
            val j = bitRev[i]
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val half = len ushr 1
            val step = n / len
            var i = 0
            while (i < n) {
                var twIdx = 0
                for (j in 0 until half) {
                    val wr = cosM[twIdx]
                    val wi = sinM[twIdx]
                    val p = i + j
                    val q = p + half
                    val vr = re[q] * wr - im[q] * wi
                    val vi = re[q] * wi + im[q] * wr
                    val ur = re[p]
                    val ui = im[p]
                    re[p] = ur + vr
                    im[p] = ui + vi
                    re[q] = ur - vr
                    im[q] = ui - vi
                    twIdx += step
                }
                i += len
            }
            len = len shl 1
        }
    }

    companion object {
        private fun isPowerOfTwo(v: Int): Boolean = v > 0 && (v and (v - 1)) == 0
    }
}