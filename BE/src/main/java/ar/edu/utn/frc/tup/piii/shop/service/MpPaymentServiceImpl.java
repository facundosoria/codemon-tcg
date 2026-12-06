package ar.edu.utn.frc.tup.piii.shop.service;

import ar.edu.utn.frc.tup.piii.shop.dto.CoinPackageResponse;
import ar.edu.utn.frc.tup.piii.shop.dto.CreatePreferenceResponse;
import ar.edu.utn.frc.tup.piii.shop.dto.PaymentHistoryResponse;
import ar.edu.utn.frc.tup.piii.shop.entity.CoinPackage;
import ar.edu.utn.frc.tup.piii.shop.entity.MpPayment;
import ar.edu.utn.frc.tup.piii.shop.repository.CoinPackageRepository;
import ar.edu.utn.frc.tup.piii.shared.metrics.CodemonMetrics;
import ar.edu.utn.frc.tup.piii.shop.repository.MpPaymentRepository;
import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.client.preference.PreferenceBackUrlsRequest;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.client.preference.PreferenceItemRequest;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.payment.Payment;
import com.mercadopago.resources.preference.Preference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class MpPaymentServiceImpl implements MpPaymentService {

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_APPROVED = "APPROVED";
    private static final String STATUS_REJECTED = "REJECTED";
    private static final String MP_STATUS_APPROVED = "approved";

    private final CoinPackageRepository coinPackageRepository;
    private final MpPaymentRepository mpPaymentRepository;
    private final ShopService shopService;
    private final CodemonMetrics metrics;

    @Value("${codemon.mercadopago.access-token}")
    private String accessToken;

    @Value("${codemon.mercadopago.sandbox:true}")
    private boolean sandbox;

    // Must point to the FRONTEND origin (e.g. http://localhost:4200), not the backend.
    // MP redirects the browser here after checkout — Spring Boot has no /shop route.
    @Value("${codemon.mercadopago.back-url-base:http://localhost:4200}")
    private String backUrlBase;

    @Override
    public List<CoinPackageResponse> getCoinPackages() {
        return coinPackageRepository.findAllByActiveTrue().stream()
                .map(p -> new CoinPackageResponse(p.getId(), p.getName(), p.getCoins(), p.getPriceArs()))
                .toList();
    }

    @Override
    @Transactional
    public CreatePreferenceResponse createPreference(Long userId, String coinPackageId) {
        CoinPackage pkg = coinPackageRepository.findById(coinPackageId)
                .filter(CoinPackage::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Coin package not found: " + coinPackageId));

        MpPayment pending = mpPaymentRepository.save(MpPayment.builder()
                .userId(userId)
                .coinPackageId(pkg.getId())
                .status(STATUS_PENDING)
                .coinsAmount(pkg.getCoins())
                .priceArs(pkg.getPriceArs())
                .build());

        try {
            MPRequestOptions options = MPRequestOptions.builder()
                    .accessToken(accessToken)
                    .build();

            PreferenceItemRequest item = PreferenceItemRequest.builder()
                    .title(pkg.getName() + " — " + pkg.getCoins() + " coins")
                    .quantity(1)
                    .unitPrice(pkg.getPriceArs())
                    .currencyId("ARS")
                    .build();

            PreferenceBackUrlsRequest backUrls = PreferenceBackUrlsRequest.builder()
                    .success(backUrlBase + "/shop?payment=success")
                    .pending(backUrlBase + "/shop?payment=pending")
                    .failure(backUrlBase + "/shop?payment=failure")
                    .build();

            PreferenceRequest request = PreferenceRequest.builder()
                    .items(List.of(item))
                    .backUrls(backUrls)
                    .externalReference(pending.getId().toString())
                    .build();

            PreferenceClient client = new PreferenceClient();
            Preference preference = client.create(request, options);

            pending.setMpPreferenceId(preference.getId());
            mpPaymentRepository.save(pending);

            String checkoutUrl = sandbox
                    ? preference.getSandboxInitPoint()
                    : preference.getInitPoint();

            log.info("MP preference created for user={} package={} preferenceId={}",
                    userId, coinPackageId, preference.getId());

            return new CreatePreferenceResponse(checkoutUrl, pending.getId());

        } catch (MPApiException e) {
            String detail = mercadoPagoErrorDetail(e);
            log.error("Failed to create MP preference for user={} package={}: {}",
                    userId, coinPackageId, detail);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not create payment preference: " + detail);
        } catch (MPException e) {
            log.error("Failed to create MP preference for user={} package={}: {}",
                    userId, coinPackageId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not create payment preference: " + e.getMessage());
        }
    }

    @Override
    @Transactional
    public void handleWebhook(Long mpPaymentId) {
        if (mpPaymentRepository.findByMpPaymentId(mpPaymentId)
                .filter(r -> STATUS_APPROVED.equals(r.getStatus()))
                .isPresent()) {
            log.info("MP payment id={} already approved, skipping", mpPaymentId);
            return;
        }

        try {
            Payment payment = fetchPayment(mpPaymentId);

            if (payment == null) {
                log.warn("Webhook received for unknown MP payment id={}", mpPaymentId);
                return;
            }

            // externalReference holds our internal MpPayment.id (set during preference creation)
            MpPayment record = mpPaymentRepository.findByMpPaymentId(mpPaymentId)
                    .or(() -> {
                        String extRef = payment.getExternalReference();
                        if (extRef == null) return java.util.Optional.empty();
                        try {
                            return mpPaymentRepository.findById(Long.parseLong(extRef));
                        } catch (NumberFormatException e) {
                            return java.util.Optional.empty();
                        }
                    })
                    .orElseGet(() -> {
                        log.warn("No local record for MP payment id={} externalRef={}",
                                mpPaymentId, payment.getExternalReference());
                        return null;
                    });

            if (record == null) {
                return;
            }

            boolean approved = MP_STATUS_APPROVED.equals(payment.getStatus());
            int updated = mpPaymentRepository.updateIfNotApproved(record.getId(), mpPaymentId,
                    approved ? STATUS_APPROVED : STATUS_REJECTED, LocalDateTime.now());

            if (updated == 0) {
                log.info("MP payment id={} already approved, skipping", mpPaymentId);
                return;
            }

            if (approved) {
                // Misma transacción que el cambio de estado: si la acreditación falla, se revierten juntos.
                shopService.addMpCoins(record.getUserId(), record.getCoinsAmount(), record.getId());
                metrics.recordCoinsPurchased(record.getCoinsAmount());
                metrics.recordRevenueArs(record.getPriceArs().doubleValue());
                log.info("MP payment approved: user={} coins={} paymentId={}",
                        record.getUserId(), record.getCoinsAmount(), mpPaymentId);
            } else {
                log.info("MP payment not approved: status={} paymentId={}",
                        payment.getStatus(), mpPaymentId);
            }

        } catch (MPApiException e) {
            String detail = mercadoPagoErrorDetail(e);
            log.error("Error processing webhook for MP payment id={}: {}", mpPaymentId, detail);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Webhook processing failed: " + detail);
        } catch (MPException e) {
            log.error("Error processing webhook for MP payment id={}: {}", mpPaymentId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Webhook processing failed: " + e.getMessage());
        }
    }

    /** Consulta el estado real del pago en Mercado Pago. */
    protected Payment fetchPayment(Long mpPaymentId) throws MPException, MPApiException {
        MPRequestOptions options = MPRequestOptions.builder()
                .accessToken(accessToken)
                .build();
        return new PaymentClient().get(mpPaymentId, options);
    }

    @Override
    @Transactional
    public void confirmByExternalRef(Long userId, Long localPaymentId) {
        MpPayment record = mpPaymentRepository.findById(localPaymentId)
                .filter(p -> p.getUserId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));

        if (STATUS_APPROVED.equals(record.getStatus())) {
            log.info("Local payment id={} already approved", localPaymentId);
            return;
        }

        if (record.getMpPaymentId() != null) {
            handleWebhook(record.getMpPaymentId());
            return;
        }

        try {
            String url = "https://api.mercadopago.com/v1/payments/search?external_reference=" + localPaymentId;
            HttpClient httpClient = HttpClient.newHttpClient();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + accessToken)
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(req, HttpResponse.BodyHandlers.ofString());

            JsonNode root = new ObjectMapper().readTree(response.body());
            JsonNode results = root.get("results");

            if (results == null || results.isEmpty()) {
                log.warn("No MP payment found yet for localPaymentId={}", localPaymentId);
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found in Mercado Pago yet");
            }

            long mpPaymentId = results.get(0).get("id").asLong();
            handleWebhook(mpPaymentId);

        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error searching MP payment for localPaymentId={}: {}", localPaymentId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not search payment: " + e.getMessage());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentHistoryResponse> getPaymentHistory(Long userId) {
        java.util.Map<String, String> packageNames = buildPackageNameMap();
        return mpPaymentRepository.findByUserIdAndStatusOrderByCreatedAtDesc(userId, STATUS_APPROVED)
                .stream()
                .map(p -> toHistoryResponse(p, packageNames))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PaymentHistoryResponse> getPaymentHistory(Long userId, Pageable pageable) {
        java.util.Map<String, String> packageNames = buildPackageNameMap();
        return mpPaymentRepository
                .findByUserIdAndStatusOrderByCreatedAtDesc(userId, STATUS_APPROVED, pageable)
                .map(p -> toHistoryResponse(p, packageNames));
    }

    private java.util.Map<String, String> buildPackageNameMap() {
        return coinPackageRepository.findAll().stream()
                .collect(java.util.stream.Collectors.toMap(
                        CoinPackage::getId,
                        CoinPackage::getName,
                        (a, b) -> a));
    }

    private PaymentHistoryResponse toHistoryResponse(MpPayment p, java.util.Map<String, String> packageNames) {
        return new PaymentHistoryResponse(
                p.getId(),
                packageNames.getOrDefault(p.getCoinPackageId(), p.getCoinPackageId()),
                p.getCoinsAmount(),
                p.getPriceArs(),
                p.getCreatedAt());
    }

    private String mercadoPagoErrorDetail(MPApiException e) {
        String content = e.getApiResponse() != null ? e.getApiResponse().getContent() : null;
        if (content == null || content.isBlank()) {
            return e.getMessage();
        }
        return "status " + e.getStatusCode() + " - " + content;
    }
}
