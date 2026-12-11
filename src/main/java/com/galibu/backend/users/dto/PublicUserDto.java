package com.galibu.backend.users.dto;

import com.galibu.backend.users.User;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Vista pública de un profesional para el directorio. Excluye email, teléfono,
 * dirección y saldo para no filtrar datos personales a otros usuarios.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PublicUserDto {

    public String id;
    public String name;
    public String role;
    public boolean verified;
    public float rating;
    public int completedJobs;
    public String workCategory;
    public String verificationStatus;
    public String profilePhotoUrl;
    public String department;
    public String municipality;
    public Double hourlyRate;
    public String workPhotos;
    public String workDescription;

    public static PublicUserDto from(User user) {
        boolean anonymized = user.isAnonymized();
        PublicUserDto dto = new PublicUserDto();
        dto.setId(user.getId());
        dto.setName(anonymized ? "Usuario eliminado"
            : (user.getName() == null ? "" : user.getName()));
        dto.setRole(user.getRole());
        dto.setVerified(user.isVerified());
        dto.setRating(user.getRating());
        dto.setCompletedJobs(user.getCompletedJobs());
        dto.setWorkCategory(anonymized ? null : user.getWorkCategory());
        dto.setVerificationStatus(user.getVerificationStatus());
        dto.setProfilePhotoUrl(anonymized ? null : user.getProfilePhotoUrl());
        dto.setDepartment(anonymized ? null : user.getDepartment());
        dto.setMunicipality(anonymized ? null : user.getMunicipality());
        dto.setHourlyRate(anonymized ? null : user.getHourlyRate());
        dto.setWorkPhotos(anonymized ? null : user.getWorkPhotos());
        dto.setWorkDescription(anonymized ? null : user.getWorkDescription());
        return dto;
    }
}

