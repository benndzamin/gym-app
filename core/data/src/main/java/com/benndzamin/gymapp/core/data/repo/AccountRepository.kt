package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.Account
import com.benndzamin.gymapp.core.data.model.Gym
import com.benndzamin.gymapp.core.data.model.StaffMember
import com.benndzamin.gymapp.core.data.util.confirmedSnapshots
import com.benndzamin.gymapp.core.data.util.toGym
import com.benndzamin.gymapp.core.data.util.toGymRequest
import com.benndzamin.gymapp.core.data.util.toPerson
import com.benndzamin.gymapp.core.data.util.toStaffMember
import com.benndzamin.gymapp.core.domain.AccountState
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Ko je prijavljen, u kojoj je teretani i šta mu se otvara. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class AccountRepository @Inject constructor(private val db: FirebaseFirestore) {

    fun account(uid: String): Flow<Account> {
        val person = db.collection("users").document(uid).confirmedSnapshots()
            // Obrisan profil daje osobu bez podataka, pa se umjesto beskrajnog učitavanja vidi da je račun blokiran.
            .map { it.toPerson() }
            .distinctUntilChanged()

        val work = person.map { it.staffGymId }.distinctUntilChanged().flatMapLatest { gymId ->
            if (gymId == null) flowOf(Work(null, null)) else combine(staff(gymId, uid), gym(gymId), ::Work)
        }
        val home = person.map { it.homeGymId }.distinctUntilChanged().flatMapLatest { gymId ->
            if (gymId == null) flowOf(null) else gym(gymId)
        }
        val access = combine(
            exists("platformAdmins", uid),
            exists("blocked", uid),
            db.collection("gymRequests").document(uid).confirmedSnapshots()
                .map { if (it.exists()) it.toGymRequest() else null },
            ::Triple,
        )

        return combine(person, work, home, access) { me, (staff, staffGym), homeGym, (isPlatform, isBlocked, request) ->
            Account(
                person = me,
                state = AccountState(
                    isPlatformAdmin = isPlatform,
                    isBlocked = isBlocked,
                    staffRole = if (staffGym != null) staff?.role else null,
                    staffGymStatus = staffGym?.status,
                    homeGymStatus = homeGym?.status,
                    requestStatus = request?.status,
                ),
                gym = if (staff != null && staffGym != null) staffGym else homeGym,
                request = request,
            )
        }.distinctUntilChanged()
    }

    private data class Work(val staff: StaffMember?, val gym: Gym?)

    private fun exists(collection: String, id: String): Flow<Boolean> =
        db.collection(collection).document(id).confirmedSnapshots().map { it.exists() }

    private fun gym(id: String): Flow<Gym?> =
        db.collection("gyms").document(id).confirmedSnapshots()
            .map<DocumentSnapshot, Gym?> { if (it.exists()) it.toGym() else null }
            .nullWhenRemoved()

    private fun staff(gymId: String, uid: String): Flow<StaffMember?> =
        db.collection("gyms").document(gymId).collection("staff").document(uid).confirmedSnapshots()
            .map { if (it.exists()) it.toStaffMember() else null }
            .nullWhenRemoved()

    /** Kad osoba bude uklonjena iz teretane, baza joj odmah zabrani čitanje. To nije greška, nego kraj pristupa. */
    private fun <T> Flow<T?>.nullWhenRemoved(): Flow<T?> = catch { e ->
        if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) emit(null) else throw e
    }
}
