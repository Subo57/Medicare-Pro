package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {
    // --- Billing Config ---
    @Query("SELECT * FROM billing_config WHERE id = 1 LIMIT 1")
    fun observeConfig(): Flow<BillingConfigEntity?>

    @Query("SELECT * FROM billing_config WHERE id = 1 LIMIT 1")
    suspend fun getConfigOnce(): BillingConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConfig(config: BillingConfigEntity)

    // --- Plans ---
    @Query("SELECT * FROM subscription_plans ORDER BY sortOrder ASC, id ASC")
    fun observeAllPlans(): Flow<List<SubscriptionPlanEntity>>

    @Query("SELECT * FROM subscription_plans ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllPlansOnce(): List<SubscriptionPlanEntity>

    @Query("SELECT * FROM subscription_plans WHERE isEnabled = 1 ORDER BY sortOrder ASC, id ASC")
    fun observeEnabledPlans(): Flow<List<SubscriptionPlanEntity>>

    @Query("SELECT * FROM subscription_plans WHERE planCode = :planCode LIMIT 1")
    suspend fun getPlanByCode(planCode: String): SubscriptionPlanEntity?

    @Query("SELECT * FROM subscription_plans WHERE id = :id LIMIT 1")
    suspend fun getPlanById(id: Long): SubscriptionPlanEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlan(plan: SubscriptionPlanEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlanIgnore(plan: SubscriptionPlanEntity): Long

    @Update
    suspend fun updatePlan(plan: SubscriptionPlanEntity)

    @Query("DELETE FROM subscription_plans WHERE id = :id")
    suspend fun deletePlanById(id: Long)

    // --- Orders (immutable financial snapshot after insert) ---
    @Query("SELECT * FROM subscription_orders ORDER BY createdAt DESC")
    fun observeAllOrders(): Flow<List<SubscriptionOrderEntity>>

    @Query("SELECT * FROM subscription_orders ORDER BY createdAt DESC")
    suspend fun getAllOrdersOnce(): List<SubscriptionOrderEntity>

    @Query("SELECT * FROM subscription_orders WHERE id = :id LIMIT 1")
    suspend fun getOrderById(id: Long): SubscriptionOrderEntity?

    @Query("SELECT * FROM subscription_orders WHERE orderRef = :orderRef LIMIT 1")
    suspend fun getOrderByRef(orderRef: String): SubscriptionOrderEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrder(order: SubscriptionOrderEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOrderIgnore(order: SubscriptionOrderEntity): Long

    @Query("UPDATE subscription_orders SET utrReference = :utr, status = :status, notes = :notes, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateOrderStatusAndUtr(id: Long, utr: String, status: String, notes: String, updatedAt: Long)

    @Query("UPDATE subscription_orders SET status = :status, notes = :notes, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateOrderStatus(id: Long, status: String, notes: String, updatedAt: Long)

    @Query("UPDATE subscription_orders SET status = :status, notes = :notes, updatedAt = :updatedAt WHERE orderRef = :orderRef")
    suspend fun updateOrderStatusByRef(orderRef: String, status: String, notes: String, updatedAt: Long): Int

    @Query("UPDATE subscription_orders SET status = :status, notes = :notes, customerEmail = :email, customerAddress = :address, utrReference = :utr, updatedAt = :updatedAt WHERE orderRef = :orderRef")
    suspend fun syncOrderFromCloudByRef(orderRef: String, status: String, notes: String, email: String, address: String, utr: String, updatedAt: Long): Int

    @Query("UPDATE subscription_orders SET autoRenewEnabled = :enabled, updatedAt = :updatedAt WHERE orderRef = :orderRef")
    suspend fun updateOrderAutoRenewByRef(orderRef: String, enabled: Boolean, updatedAt: Long)

    @Query("DELETE FROM subscription_orders WHERE orderRef = :orderRef")
    suspend fun deleteOrderByRef(orderRef: String): Int

    // --- 18-Digit Activation Codes ---
    @Query("SELECT * FROM activation_codes ORDER BY issuedAt DESC")
    fun observeAllCodes(): Flow<List<ActivationCodeEntity>>

    @Query("SELECT * FROM activation_codes ORDER BY issuedAt DESC")
    suspend fun getAllCodesOnce(): List<ActivationCodeEntity>

    @Query("SELECT * FROM activation_codes WHERE codeHash = :hash LIMIT 1")
    suspend fun getCodeByHash(hash: String): ActivationCodeEntity?

    @Query("SELECT * FROM activation_codes WHERE orderId = :orderId ORDER BY issuedAt DESC LIMIT 1")
    suspend fun getLatestCodeForOrder(orderId: Long): ActivationCodeEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCode(code: ActivationCodeEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCodeIgnore(code: ActivationCodeEntity): Long

    @Query("UPDATE activation_codes SET status = 'REDEEMED', redeemedByDeviceId = :deviceId, redeemedAt = :redeemedAt WHERE id = :id AND status = 'ISSUED'")
    suspend fun markCodeRedeemed(id: Long, deviceId: String, redeemedAt: Long): Int

    @Query("UPDATE activation_codes SET status = 'REVOKED' WHERE id = :id AND status = 'ISSUED'")
    suspend fun revokeCode(id: Long): Int

    @Query("DELETE FROM activation_codes WHERE id = :id")
    suspend fun deleteCodeById(id: Long): Int

    @Query("SELECT * FROM activation_codes WHERE orderRef = :orderRef")
    suspend fun getCodesByOrderRef(orderRef: String): List<ActivationCodeEntity>

    @Query("DELETE FROM activation_codes WHERE orderRef = :orderRef")
    suspend fun deleteCodesByOrderRef(orderRef: String): Int

    @Query("DELETE FROM activation_codes WHERE codeHash = :hash")
    suspend fun deleteCodeByHash(hash: String): Int

    // --- App Subscription State ---
    @Query("SELECT * FROM app_subscription_state WHERE id = 1 LIMIT 1")
    fun observeAppState(): Flow<AppSubscriptionStateEntity?>

    @Query("SELECT * FROM app_subscription_state WHERE id = 1 LIMIT 1")
    suspend fun getAppStateOnce(): AppSubscriptionStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppState(state: AppSubscriptionStateEntity)

    // --- Append-only Audit Logs ---
    @Query("SELECT * FROM billing_audit_logs ORDER BY timestamp DESC LIMIT 500")
    fun observeAuditLogs(): Flow<List<BillingAuditLogEntity>>

    @Query("SELECT * FROM billing_audit_logs ORDER BY timestamp DESC LIMIT 500")
    suspend fun getAuditLogsOnce(): List<BillingAuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAuditLog(log: BillingAuditLogEntity): Long

    // --- Generated Order Cleanup Helpers ---
    @Query("SELECT * FROM subscription_orders WHERE status NOT IN ('UNLOCKED', 'APPROVED', 'REDEEMED')")
    suspend fun getGeneratedNonUnlockedOrdersOnce(): List<SubscriptionOrderEntity>

    // --- 2-Day User Activity Logs ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUserActivity(entry: UserActivityEntity): Long

    @Query("SELECT * FROM user_activity_logs WHERE expiresAtMillis > :nowMillis ORDER BY createdAtMillis DESC LIMIT 500")
    fun observeActiveUserActivities(nowMillis: Long = System.currentTimeMillis()): Flow<List<UserActivityEntity>>

    @Query("SELECT * FROM user_activity_logs WHERE expiresAtMillis > :nowMillis ORDER BY createdAtMillis DESC LIMIT 500")
    suspend fun getActiveUserActivitiesOnce(nowMillis: Long = System.currentTimeMillis()): List<UserActivityEntity>

    @Query("DELETE FROM user_activity_logs WHERE expiresAtMillis <= :nowMillis")
    suspend fun pruneExpiredUserActivities(nowMillis: Long = System.currentTimeMillis()): Int
}
