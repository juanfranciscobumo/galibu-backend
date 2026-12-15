package com.galibu.backend.jobs;

import com.galibu.backend.jobs.dto.CreateJobRequest;
import com.galibu.backend.jobs.dto.JobDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/jobs")
public class JobController {

    private static final Logger log = LoggerFactory.getLogger(JobController.class);

    private final JobService service;

    public JobController(JobService service) {
        this.service = service;
    }

    @GetMapping("/open")
    public List<JobDto> open() {
        log.debug("jobs open");
        return service.list(null, null, null, "OPEN");
    }

    @GetMapping
    public List<JobDto> list(
        Authentication auth,
        @RequestParam(required = false) String clientId,
        @RequestParam(required = false) String professionalId,
        @RequestParam(required = false) String status
    ) {
        log.debug("jobs list userId={}", auth.getName());
        return service.list(auth.getName(), clientId, professionalId, status);
    }

    @GetMapping("/{id}")
    public JobDto get(Authentication auth, @PathVariable String id) {
        log.debug("jobs get userId={} jobId={}", auth.getName(), id);
        return service.get(auth.getName(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JobDto create(Authentication auth, @Valid @RequestBody CreateJobRequest request) {
        log.info("jobs create userId={}", auth.getName());
        try {
            JobDto response = service.create(auth.getName(), request);
            log.info("jobs create success userId={} jobId={}", auth.getName(), response.id);
            return response;
        } catch (Exception ex) {
            log.warn("jobs create failed userId={} error={}", auth.getName(), ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @PatchMapping("/{id}/cancel")
    public JobDto cancel(
        Authentication auth, @PathVariable String id,
        @RequestParam(required = false) String reason
    ) {
        log.info("jobs cancel userId={} jobId={}", auth.getName(), id);
        return service.cancel(auth.getName(), id, reason);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication auth, @PathVariable String id) {
        log.info("jobs delete userId={} jobId={}", auth.getName(), id);
        service.delete(auth.getName(), id);
    }

    @PostMapping("/{id}/accept")
    public JobDto accept(Authentication auth, @PathVariable String id) {
        log.info("jobs accept userId={} jobId={}", auth.getName(), id);
        return service.acceptJob(auth.getName(), id);
    }

    @PostMapping("/{id}/apply")
    public JobDto apply(Authentication auth, @PathVariable String id) {
        log.info("jobs apply userId={} jobId={}", auth.getName(), id);
        return service.apply(auth.getName(), id);
    }

    @PostMapping("/{id}/client-accept")
    public JobDto clientAccept(Authentication auth, @PathVariable String id) {
        log.info("jobs client-accept userId={} jobId={}", auth.getName(), id);
        return service.clientAccept(auth.getName(), id);
    }

    @PostMapping("/{id}/professional-accept")
    public JobDto professionalAccept(Authentication auth, @PathVariable String id) {
        log.info("jobs professional-accept userId={} jobId={}", auth.getName(), id);
        return service.professionalAccept(auth.getName(), id);
    }

    @PostMapping("/{id}/reject")
    public JobDto reject(Authentication auth, @PathVariable String id) {
        log.info("jobs reject userId={} jobId={}", auth.getName(), id);
        return service.rejectApplication(auth.getName(), id);
    }

    @PostMapping("/{id}/start")
    public JobDto startService(Authentication auth, @PathVariable String id,
            @Valid @RequestBody StartServiceRequest request) {
        log.info("jobs startService userId={} jobId={}", auth.getName(), id);
        return service.startService(auth.getName(), id, request.verificationCode());
    }

    @PostMapping("/{id}/finish")
    public JobDto finishService(
        Authentication auth, @PathVariable String id, @Valid @RequestBody FinishServiceRequest request
    ) {
        log.info("jobs finishService userId={} jobId={} stars={}", auth.getName(), id, request.stars());
        return service.finishService(auth.getName(), id, request.stars(), request.comment());
    }

    public record FinishServiceRequest(
        @Min(value = 0, message = "La calificación debe estar entre 0 y 5 estrellas")
        @Max(value = 5, message = "La calificación debe estar entre 0 y 5 estrellas")
        Integer stars,
        @Size(max = 2000) String comment
    ) {
    }

    public record StartServiceRequest(
        @Pattern(regexp = "\\d{6}", message = "El código debe tener 6 dígitos")
        String verificationCode
    ) {
    }
}