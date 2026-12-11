package vn.vithe

import android.app.Application
import vn.vithe.data.AppDatabase
import vn.vithe.data.Repository
import vn.vithe.reminder.Reminders

class ViTheApp : Application() {
    lateinit var repository: Repository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = Repository(AppDatabase.get(this).dao())
        Reminders.createChannel(this)
        Reminders.scheduleDaily(this)
    }
}
