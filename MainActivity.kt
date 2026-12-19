package com.sunnahsteps.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

data class Habit(val name: String, val done: Boolean = false, val lastDone: String = "", val streak: Int = 0)

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("sunnahsteps", MODE_PRIVATE) }
    private val habits = mutableListOf<Habit>()
    private lateinit var listBox: LinearLayout
    private lateinit var statusText: TextView
    private val green = Color.rgb(35, 105, 57)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createChannel()
        requestNotificationPermission()
        loadHabits()
        buildUi()
        refreshList()
        scheduleReminder()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 20)
            setBackgroundColor(Color.rgb(246, 249, 245))
        }
        val title = TextView(this).apply {
            text = "SunnahSteps"
            textSize = 28f; setTextColor(green); setTypeface(null, 1)
        }
        root.addView(title)
        root.addView(TextView(this).apply {
            text = "Bangun kebiasaan Sunnah, selangkah demi selangkah"
            textSize = 14f; setTextColor(Color.DKGRAY); setPadding(0, 4, 0, 18)
        })
        statusText = TextView(this).apply { textSize = 16f; setTextColor(green); setPadding(0, 8, 0, 12) }
        root.addView(statusText)
        val add = Button(this).apply { text = "+ Tambah ibadah Sunnah"; setOnClickListener { addHabit() } }
        root.addView(add)
        val reminder = Button(this).apply {
            text = "Atur waktu pengingat"
            setOnClickListener { chooseReminderTime() }
        }
        root.addView(reminder)
        val scroll = ScrollView(this)
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listBox)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun addHabit() {
        val input = EditText(this).apply { hint = "Contoh: Membaca Al-Qur'an"; setSingleLine() }
        AlertDialog.Builder(this).setTitle("Tambah ibadah Sunnah").setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) { habits.add(Habit(name)); saveHabits(); refreshList() }
            }.setNegativeButton("Batal", null).show()
    }

    private fun refreshList() {
        listBox.removeAllViews()
        val doneCount = habits.count { it.done }
        statusText.text = "Progres hari ini: $doneCount / ${habits.size} selesai"
        habits.forEachIndexed { index, habit ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 12, 16, 8)
                setBackgroundColor(Color.WHITE)
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val check = CheckBox(this).apply {
                text = habit.name; textSize = 16f; isChecked = habit.done
                setOnCheckedChangeListener { _, checked ->
                    if (checked != habits[index].done) {
                        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                        val old = habits[index]
                        val streak = if (old.lastDone == yesterday()) old.streak + 1 else if (old.lastDone == today) old.streak else 1
                        habits[index] = old.copy(done = checked, lastDone = if (checked) today else old.lastDone, streak = if (checked) streak else old.streak)
                        saveHabits(); refreshList()
                    }
                }
            }
            row.addView(check, LinearLayout.LayoutParams(0, -2, 1f))
            val edit = Button(this).apply { text = "⋮"; setOnClickListener { editHabit(index) } }
            row.addView(edit)
            card.addView(row)
            card.addView(TextView(this).apply {
                text = "Streak: ${habit.streak} hari"; textSize = 13f; setTextColor(green); setPadding(42, 0, 0, 4)
            })
            listBox.addView(card)
            val gap = View(this); gap.layoutParams = LinearLayout.LayoutParams(1, 10); listBox.addView(gap)
        }
    }

    private fun editHabit(i: Int) {
        val input = EditText(this).apply { setText(habits[i].name); setSingleLine() }
        AlertDialog.Builder(this).setTitle("Ubah nama ibadah").setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) habits[i] = habits[i].copy(name = name)
                saveHabits(); refreshList()
            }.setNeutralButton("Hapus") { _, _ ->
                habits.removeAt(i); saveHabits(); refreshList()
            }.setNegativeButton("Batal", null).show()
    }

    private fun chooseReminderTime() {
        val cal = Calendar.getInstance()
        val picker = TimePickerDialog(this, { _, hour, minute ->
            prefs.edit().putInt("hour", hour).putInt("minute", minute).apply()
            scheduleReminder()
            Toast.makeText(this, "Pengingat disetel pukul %02d:%02d".format(hour, minute), Toast.LENGTH_LONG).show()
        }, prefs.getInt("hour", 20), prefs.getInt("minute", 0), true)
        picker.show()
    }

    private fun scheduleReminder() {
        val intent = Intent(this, ReminderReceiver::class.java)
        val pending = PendingIntent.getBroadcast(this, 200, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, prefs.getInt("hour", 20))
            set(Calendar.MINUTE, prefs.getInt("minute", 0)); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val alarm = getSystemService(ALARM_SERVICE) as AlarmManager
        alarm.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.timeInMillis, AlarmManager.INTERVAL_DAY, pending)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("sunnah_reminder", "Pengingat Sunnah", NotificationManager.IMPORTANCE_DEFAULT)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
    }
    private fun loadHabits() {
        val arr = JSONArray(prefs.getString("habits", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            habits.add(Habit(o.optString("name"), o.optBoolean("done"), o.optString("lastDone"), o.optInt("streak")))
        }
    }
    private fun saveHabits() {
        val arr = JSONArray()
        habits.forEach { h -> arr.put(JSONObject().put("name", h.name).put("done", h.done).put("lastDone", h.lastDone).put("streak", h.streak)) }
        prefs.edit().putString("habits", arr.toString()).apply()
    }
    private fun yesterday(): String {
        val c = Calendar.getInstance(); c.add(Calendar.DAY_OF_YEAR, -1)
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(c.time)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, "sunnah_reminder") else Notification.Builder(context)
        val n = builder.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Waktunya ibadah Sunnah")
            .setContentText("Yuk, cek dan lanjutkan kebiasaan Sunnah hari ini.")
            .setAutoCancel(true).build()
        nm.notify(200, n)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            val p = context.getSharedPreferences("sunnahsteps", Context.MODE_PRIVATE)
            val i = Intent(context, ReminderReceiver::class.java)
            val pi = PendingIntent.getBroadcast(context, 200, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, p.getInt("hour", 20)); set(Calendar.MINUTE, p.getInt("minute", 0)); set(Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.timeInMillis, AlarmManager.INTERVAL_DAY, pi)
        }
    }
}
