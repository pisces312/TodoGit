package com.pisces312.todogit.service

class UpgradeStep(
    val version: Int,
    val upgrade: () -> Upgrade,
)
