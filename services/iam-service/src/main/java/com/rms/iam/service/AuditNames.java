package com.rms.iam.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rms.iam.entity.Invitation;
import com.rms.iam.entity.Tenant;
import com.rms.iam.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
public class AuditNames {
    private static final String ACCENTS = "àáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđ";
    private static final String ASCII = normalize(ACCENTS);

    private final EntityManager entities;
    private final ObjectMapper json;

    public AuditNames(EntityManager entities, ObjectMapper json) {
        this.entities = entities;
        this.json = json;
    }

    public List<UUID> tenantIds(String text) {
        return matchingIds(Tenant.class, text, "name");
    }

    public List<UUID> userIds(String text) {
        return matchingIds(User.class, text, "fullName", "email");
    }

    public List<UUID> registrationIds(String text) {
        return matchingIds(User.class, text, "fullName", "email", "pendingCompanyName");
    }

    public List<UUID> invitationIds(String text) {
        return matchingIds(Invitation.class, text, "invitedEmail");
    }

    private List<UUID> matchingIds(Class<?> type, String text, String... fields) {
        if (!StringUtils.hasText(text)) return null;
        var cb = entities.getCriteriaBuilder();
        var query = cb.createQuery(UUID.class);
        var root = query.from(type);
        return entities.createQuery(query.select(root.get("id")).where(cb.or(Stream.of(fields)
                .map(field -> contains(cb, root.get(field), text)).toArray(Predicate[]::new))))
                .getResultList();
    }

    static Predicate contains(CriteriaBuilder cb, Expression<String> field, String text) {
        var value = cb.function("translate", String.class, cb.lower(field), cb.literal(ACCENTS), cb.literal(ASCII));
        String pattern = "%" + normalize(text.strip()).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return cb.like(value, pattern, '!');
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('đ', 'd');
    }

    public Directory directory(Stream<UUID> tenants, Stream<UUID> users, Stream<UUID> invitations) {
        var tenantNames = load(Tenant.class, tenants).stream()
                .collect(Collectors.toMap(Tenant::getId, Tenant::getName));
        var accounts = load(User.class, users).stream().collect(Collectors.toMap(User::getId,
                user -> new Account(first(user.getFullName(), user.getEmail()), user.getPendingCompanyName())));
        var invitationNames = load(Invitation.class, invitations).stream()
                .collect(Collectors.toMap(Invitation::getId, Invitation::getInvitedEmail));
        return new Directory(tenantNames, accounts, invitationNames);
    }

    private <T> List<T> load(Class<T> type, Stream<UUID> ids) {
        List<UUID> keys = ids.filter(Objects::nonNull).distinct().toList();
        if (keys.isEmpty()) return List.of();
        var query = entities.getCriteriaBuilder().createQuery(type);
        var root = query.from(type);
        return entities.createQuery(query.select(root).where(root.get("id").in(keys))).getResultList();
    }

    public String historicalName(String state) {
        if (!StringUtils.hasText(state)) return null;
        try {
            var snapshot = json.readTree(state);
            if (snapshot == null) return null;
            return first(snapshot.path("company").asText(null), snapshot.path("fullName").asText(null),
                    snapshot.path("name").asText(null), snapshot.path("email").asText(null));
        } catch (JsonProcessingException ignored) {
            return null;
        }
    }

    static String first(String... values) {
        return Stream.of(values).filter(StringUtils::hasText).findFirst().orElse(null);
    }

    static UUID parseId(String value) {
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public record Directory(Map<UUID, String> tenants, Map<UUID, Account> accounts, Map<UUID, String> invitations) {
        public String userName(UUID id) {
            Account account = accounts.get(id);
            return account == null ? null : account.name();
        }
    }

    public record Account(String name, String pendingCompanyName) {}
}
