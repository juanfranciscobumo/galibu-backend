package com.galibu.backend.jobs.dto;

import com.galibu.backend.jobs.Job;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class JobDto {

    public String id;
    public String category;
    public String title;
    public String description;
    public double budgetMin;
    public String address;
    public double latitude;
    public double longitude;
    public String status;
    public String clientId;
    public String clientName;
    public String professionalId;
    public String professionalName;
    public String parentJobId;
    public Double finalPrice;
    public long createdAt;
    public Float completionRating;
    public String completionReview;
    public Float clientRatingOfPro;
    public String clientReviewOfPro;
    public Float proRatingOfClient;
    public String proReviewOfClient;
    public String department;
    public String municipality;
    public Double proHourlyRate;
    public Double suggestedPrice;
    public Double counterOfferAmount;
    public String counterOfferSender;
    public String source;
    public String verificationCode;
    public String photos;
    public long updatedAt;

    /**
     * Vista por defecto: sin código de verificación. Cualquier llamador que no
     * identifique al espectador obtiene el DTO "seguro" (marketplace, listas
     * públicas, notificaciones). El código solo se entrega al cliente dueño.
     */
    public static JobDto from(Job job) {
        return from(job, null);
    }

    /**
     * Vista consciente del espectador: únicamente el cliente que creó la
     * solicitud recibe el código de verificación de 6 dígitos. El profesional
     * (aunque esté asignado) nunca lo ve por API: debe pedírselo al cliente.
     */
    public static JobDto from(Job job, String viewerId) {
        JobDto dto = new JobDto();
        dto.setId(job.getId());
        dto.setCategory(job.getCategory());
        dto.setTitle(job.getTitle() == null ? "" : job.getTitle());
        dto.setDescription(job.getDescription() == null ? "" : job.getDescription());
        dto.setBudgetMin(job.getBudgetMin());
        dto.setAddress(job.getAddress() == null ? "" : job.getAddress());
        dto.setLatitude(job.getLatitude());
        dto.setLongitude(job.getLongitude());
        dto.setStatus(job.getStatus());
        dto.setClientId(job.getClientId());
        dto.setClientName(job.getClientName());
        dto.setProfessionalId(job.getProfessionalId());
        dto.setProfessionalName(job.getProfessionalName());
        dto.setParentJobId(job.getParentJobId());
        dto.setFinalPrice(job.getFinalPrice());
        dto.setCreatedAt(job.getCreatedAt());
        dto.setCompletionRating(job.getCompletionRating());
        dto.setCompletionReview(job.getCompletionReview());
        dto.setClientRatingOfPro(job.getClientRatingOfPro());
        dto.setClientReviewOfPro(job.getClientReviewOfPro());
        dto.setProRatingOfClient(job.getProRatingOfClient());
        dto.setProReviewOfClient(job.getProReviewOfClient());
        dto.setDepartment(job.getDepartment());
        dto.setMunicipality(job.getMunicipality());
        dto.setProHourlyRate(job.getProHourlyRate());
        dto.setSuggestedPrice(job.getSuggestedPrice());
        dto.setCounterOfferAmount(job.getCounterOfferAmount());
        dto.setCounterOfferSender(job.getCounterOfferSender());
        dto.setSource(job.getSource());
        // El código solo se entrega al cliente dueño, con un profesional ya
        // asignado (no mientras hay postulaciones pendientes) y una vez aceptada
        // la contratación. Al iniciar el servicio se consume (se borra) y deja
        // de exponerse.
        boolean codeVisible = viewerId != null && viewerId.equals(job.getClientId())
            && job.getProfessionalId() != null && !job.getProfessionalId().isBlank()
            && ("ACCEPTED".equals(job.getStatus()) || "ASSIGNED".equals(job.getStatus()));
        dto.setVerificationCode(codeVisible ? job.getVerificationCode() : null);
        dto.setPhotos(job.getPhotos());
        dto.setUpdatedAt(job.getUpdatedAt());
        return dto;
    }
}

