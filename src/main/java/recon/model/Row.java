package recon.model;

import jakarta.persistence.Embeddable;

@Embeddable
public record Row(String id, String status) {}
