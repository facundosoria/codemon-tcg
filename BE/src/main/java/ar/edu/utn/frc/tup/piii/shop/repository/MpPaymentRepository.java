package ar.edu.utn.frc.tup.piii.shop.repository;

import ar.edu.utn.frc.tup.piii.shop.entity.MpPayment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface MpPaymentRepository extends JpaRepository<MpPayment, Long> {

    Optional<MpPayment> findByMpPreferenceId(String mpPreferenceId);

    Optional<MpPayment> findByMpPaymentId(Long mpPaymentId);

    /**
     * Cambia el estado solo si el registro todavía no está APPROVED. La condición va en el
     * mismo UPDATE: entre confirmaciones simultáneas, la base deja pasar una sola.
     *
     * @return 1 si este llamado hizo el cambio; 0 si el pago ya estaba aprobado
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update MpPayment p
               set p.status = :status, p.mpPaymentId = :mpPaymentId, p.updatedAt = :now
             where p.id = :id and p.status <> 'APPROVED'
            """)
    int updateIfNotApproved(@Param("id") Long id,
                            @Param("mpPaymentId") Long mpPaymentId,
                            @Param("status") String status,
                            @Param("now") LocalDateTime now);

    List<MpPayment> findByUserIdAndStatusOrderByCreatedAtDesc(Long userId, String status);

    Page<MpPayment> findByUserIdAndStatusOrderByCreatedAtDesc(Long userId, String status, Pageable pageable);
}
