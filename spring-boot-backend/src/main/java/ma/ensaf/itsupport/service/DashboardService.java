package ma.ensaf.itsupport.service;

import lombok.RequiredArgsConstructor;
import ma.ensaf.itsupport.dto.DashboardStatsDto;
import ma.ensaf.itsupport.entity.Ticket;
import ma.ensaf.itsupport.entity.User;
import ma.ensaf.itsupport.repository.CategoryRepository;
import ma.ensaf.itsupport.repository.TicketRepository;
import ma.ensaf.itsupport.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;

    public DashboardStatsDto getStats(String email) {
        User current = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        boolean isTech = current.getRole() == User.Role.TECHNICIEN;

        List<Ticket> base = isTech
                ? ticketRepository.findByTechnicienId(current.getId())
                : ticketRepository.findAll();

        long ouverts = base.stream().filter(t -> t.getStatut() == Ticket.TicketStatus.OUVERT).count();
        long enCours = base.stream().filter(t -> t.getStatut() == Ticket.TicketStatus.EN_COURS).count();
        long resolus = base.stream().filter(t -> t.getStatut() == Ticket.TicketStatus.RESOLU).count();
        long clotures = base.stream().filter(t -> t.getStatut() == Ticket.TicketStatus.CLOTURE).count();

        double avgHours = base.stream()
                .filter(t -> t.getDateResolution() != null)
                .mapToDouble(t -> Duration.between(t.getDateCreation(), t.getDateResolution()).toMinutes() / 60.0)
                .average()
                .orElse(0.0);

        List<Ticket> nonAnnulesList = base.stream()
                .filter(t -> t.getStatut() != Ticket.TicketStatus.ANNULE)
                .toList();
        long nonAnnules = nonAnnulesList.size();
        long taux = nonAnnules > 0 ? Math.round(((resolus + clotures) * 100.0) / nonAnnules) : 0;

        long slaDepasses = nonAnnulesList.stream().filter(this::isSlaBreached).count();
        long slaRespectePourcent = nonAnnules > 0
                ? Math.round(((nonAnnules - slaDepasses) * 100.0) / nonAnnules)
                : 100;

        var parCategorie = categoryRepository.findAll().stream()
                .map(c -> new DashboardStatsDto.CountItem(c.getNom(),
                        base.stream().filter(t -> t.getCategory().getId().equals(c.getId())).count()))
                .toList();

        var parPriorite = Arrays.stream(Ticket.TicketPriority.values())
                .map(p -> new DashboardStatsDto.CountItem(p.name(),
                        base.stream().filter(t -> t.getPriorite() == p).count()))
                .toList();

        return new DashboardStatsDto(
                isTech ? "PERSONNEL" : "GLOBAL",
                base.size(), ouverts, enCours, resolus, clotures,
                Math.round(avgHours * 10.0) / 10.0, taux,
                slaDepasses, slaRespectePourcent,
                parCategorie, parPriorite
        );
    }

    private boolean isSlaBreached(Ticket t) {
        int hours = switch (t.getPriorite()) {
            case CRITIQUE -> 4;
            case HAUTE -> 8;
            case MOYENNE -> 24;
            case BASSE -> 72;
        };
        LocalDateTime echeance = t.getDateCreation().plusHours(hours);
        if (t.getDateResolution() != null) {
            return t.getDateResolution().isAfter(echeance);
        }
        if (t.getStatut() == Ticket.TicketStatus.CLOTURE && t.getDateCloture() != null) {
            return t.getDateCloture().isAfter(echeance);
        }
        return LocalDateTime.now().isAfter(echeance);
    }
}
