package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LocalUserProfileEntity::class,
        RecipeEntity::class,
        FolderEntity::class,
        GroceryListEntity::class,
        GroceryItemEntity::class,
        ImportJobEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SimmerDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun recipeDao(): RecipeDao
    abstract fun folderDao(): FolderDao
    abstract fun groceryDao(): GroceryDao
    abstract fun importJobDao(): ImportJobDao

    companion object {
        @Volatile
        private var INSTANCE: SimmerDatabase? = null

        fun getInstance(context: Context): SimmerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SimmerDatabase::class.java,
                    "simmer_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
