package com.sonder.app.data.repository

import android.content.Context

/**
 * Repository abstracting vault media operations.
 */
interface VaultRepository

class DefaultVaultRepository(private val context: Context) : VaultRepository
