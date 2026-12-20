package com.pisces312.todogit.reminders

import kotlin.random.Random as KRandom

open class Random {
    open fun nextFloat(seed: Long): Float {
        return KRandom(seed).nextFloat()
    }
}
