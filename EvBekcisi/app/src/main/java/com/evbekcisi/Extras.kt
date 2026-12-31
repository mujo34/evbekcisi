package com.evbekcisi

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Extras {
    const val PICK = 77
    private val places = listOf("Sancaktepe") + "Adana Adıyaman Afyonkarahisar Ağrı Amasya Ankara Antalya Artvin Aydın Balıkesir Bilecik Bingöl Bitlis Bolu Burdur Bursa Çanakkale Çankırı Çorum Denizli Diyarbakır Edirne Elazığ Erzincan Erzurum Eskişehir Gaziantep Giresun Gümüşhane Hakkari Hatay Isparta Mersin İstanbul İzmir Kars Kastamonu Kayseri Kırklareli Kırşehir Kocaeli Konya Kütahya Malatya Manisa Kahramanmaraş Mardin Muğla Muş Nevşehir Niğde Ordu Rize Sakarya Samsun Siirt Sinop Sivas Tekirdağ Tokat Trabzon Tunceli Şanlıurfa Uşak Van Yozgat Zonguldak Aksaray Bayburt Karaman Kırıkkale Batman Şırnak Bartın Ardahan Iğdır Yalova Karabük Kilis Osmaniye Düzce".split(" ")
    private val sounds = arrayOf("Siren", "Hızlı bip", "Zil", "Kendi sesim")

    fun store(c: Context) = c.getSharedPreferences("extras", Context.MODE_PRIVATE)
    fun sound(c: Context) = store(c).getInt("sound", 0)
    fun silent(c: Context) = store(c).getBoolean("silent", false)
    fun vibrate(c: Context) = store(c).getBoolean("vibrate", true)
    fun place(c: Context) = store(c).getString("place", null) ?: "Sancaktepe"
    fun flag(c: Context, key: String) = store(c).getBoolean(key, key != "camera")
    fun custom(c: Context) = File(c.filesDir, "alarm_sesi")
    const val SOUND = 78

    private var coords: Triple<String, Double, Double>? = null

    /** Arka plan iş parçacığında çağrılır: şehrin koordinatını bulur. */
    fun coords(c: Context): Triple<String, Double, Double> {
        val name = place(c)
        coords?.let { if (it.first == name) return it }
        if (name == "Sancaktepe") return Triple(name, 40.99, 29.23)
        val url = java.net.URL("http://geocoding-api.open-meteo.com/v1/search?count=1&language=tr&countryCode=TR&name=" +
            java.net.URLEncoder.encode(name, "UTF-8"))
        val r = org.json.JSONObject(url.readText()).getJSONArray("results").getJSONObject(0)
        return Triple(name, r.getDouble("latitude"), r.getDouble("longitude")).also { coords = it }
    }

    fun upright(f: File) {
        try {
            val angle = angle(f)
            if (angle == 0f) return
            val src = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 })
            val m = android.graphics.Matrix().apply { postRotate(angle) }
            val out = android.graphics.Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
            f.outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        } catch (ignored: Throwable) {
        }
    }

    private fun angle(f: File) = when (android.media.ExifInterface(f.path)
        .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
        3 -> 180f
        6 -> 90f
        8 -> 270f
        else -> 0f
    }

    private fun load(f: File): android.graphics.Bitmap? {
        val src = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 4 }) ?: return null
        val m = android.graphics.Matrix().apply { postRotate(angle(f)) }
        return android.graphics.Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    fun setup(a: Activity, onPlace: () -> Unit) {
        val title = a.findViewById<TextView>(R.id.titleText)
        title.text = store(a).getString("title", "GÖKÇE AİLESİ")
        title.setOnClickListener {
            val input = EditText(a).apply { setText(title.text) }
            AlertDialog.Builder(a).setTitle("Üst isim").setView(input)
                .setPositiveButton("Kaydet") { _, _ ->
                    title.text = input.text.toString()
                    store(a).edit().putString("title", input.text.toString()).apply()
                }.show()
        }
        val box = a.findViewById<LinearLayout>(R.id.extraBox)
        fun row(label: () -> String, click: (Button) -> Unit) {
            val b = Button(a)
            b.isAllCaps = false
            b.setBackgroundResource(R.drawable.bg_frame)
            b.setTextColor(-1)
            b.text = label()
            b.setOnClickListener { click(b); b.text = label() }
            box.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 })
        }
        fun choose(items: Array<String>, done: (Int) -> Unit) {
            AlertDialog.Builder(a).setItems(items) { _, i -> done(i) }.show()
        }
        a.findViewById<TextView>(R.id.cityText).text = place(a)
        row({ "Şehir: " + place(a) }) { b ->
            choose(places.toTypedArray()) { i ->
                store(a).edit().putString("place", places[i]).apply()
                b.text = "Şehir: " + places[i]
                a.findViewById<TextView>(R.id.cityText).text = places[i]
                onPlace()
            }
        }
        row({ "Alarm sesi: " + sounds[sound(a)] }) { b ->
            choose(sounds) { i ->
                store(a).edit().putInt("sound", i).apply()
                b.text = "Alarm sesi: " + sounds[i]
                if (i == 3) a.startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("audio/*"), SOUND)
            }
        }
        row({ "Titreşim: " + if (vibrate(a)) "Açık" else "Kapalı" }) {
            store(a).edit().putBoolean("vibrate", !vibrate(a)).apply()
        }
        row({ "Sessiz alarm: " + if (silent(a)) "Açık" else "Kapalı" }) {
            store(a).edit().putBoolean("silent", !silent(a)).apply()
        }
        row({ "Telegram mesajı: " + if (flag(a, "message")) "Açık" else "Kapalı" }) {
            store(a).edit().putBoolean("message", !flag(a, "message")).apply()
        }
        row({ "Slayt ekranı: " + if (flag(a, "slide")) "Açık" else "Kapalı" }) {
            store(a).edit().putBoolean("slide", !flag(a, "slide")).apply()
        }
        row({ "Canlı kamera görüntüsü: " + if (flag(a, "camera")) "Açık" else "Kapalı" }) {
            store(a).edit().putBoolean("camera", !flag(a, "camera")).apply()
        }
        row({ "Slayt fotoğraflarını seç (uzun basın)" }) {
            a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PICK)
        }
        a.findViewById<TextView>(R.id.historyButton).setOnClickListener { history(a) }

        val slide = a.findViewById<ImageView>(R.id.slideView)
        val preview = a.findViewById<androidx.camera.view.PreviewView>(R.id.previewView)
        var index = 0
        var ticks = 0
        slide.post(object : Runnable {
            override fun run() {
                val camera = flag(a, "camera")
                val files = File(a.filesDir, "slayt").listFiles().orEmpty()
                val show = camera || (flag(a, "slide") && files.isNotEmpty())
                slide.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
                if (camera) {
                    preview.bitmap?.let { slide.setImageBitmap(it) }
                    ticks = 0
                } else if (show && ticks-- <= 0) {
                    slide.setImageBitmap(load(files[index++ % files.size]))
                    ticks = 30
                }
                slide.rootView.postDelayed(this, 200)
            }
        })
    }

    fun pickedSound(a: Activity, data: Intent?) {
        val uri = data?.data ?: return
        try {
            a.contentResolver.openInputStream(uri)?.use { input -> custom(a).outputStream().use { input.copyTo(it) } }
        } catch (ignored: Exception) {
        }
    }

    fun picked(a: Activity, data: Intent?) {
        val clip = data?.clipData
        val uris = if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri }
        else listOfNotNull(data?.data)
        if (uris.isEmpty()) return
        val dir = File(a.filesDir, "slayt")
        dir.deleteRecursively()
        dir.mkdirs()
        uris.take(20).forEachIndexed { i, uri ->
            try {
                a.contentResolver.openInputStream(uri)?.use { input ->
                    File(dir, "$i.jpg").outputStream().use { input.copyTo(it) }
                }
            } catch (ignored: Exception) {
            }
        }
    }

    private fun history(a: Activity) {
        val files = File(a.filesDir, "olaylar").listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        val format = SimpleDateFormat("d MMMM yyyy  HH:mm:ss", Locale("tr", "TR"))
        val dialog = AlertDialog.Builder(a).setTitle("Geçmiş").setNegativeButton("Kapat", null)
        if (files.isEmpty()) dialog.setMessage("Kayıt yok")
        else dialog.setItems(files.map { format.format(Date(it.lastModified())) }.toTypedArray()) { _, i ->
            val image = ImageView(a).apply { adjustViewBounds = true; setImageBitmap(load(files[i])) }
            AlertDialog.Builder(a).setTitle(format.format(Date(files[i].lastModified())))
                .setView(image).setPositiveButton("Kapat", null).show()
        }
        dialog.show()
    }
}
