package com.ecommerce.identity.admin.adapter.persistence;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import com.ecommerce.identity.admin.application.port.AdministratorQueries;
import com.ecommerce.identity.admin.domain.Permission;
import com.ecommerce.identity.generated.jooq.tables.Permissions;
import com.ecommerce.identity.generated.jooq.tables.Roles;

@Repository
class SpringDataAdministratorQueries implements AdministratorQueries {
    private final SpringDataAdministratorRepository administrators;
    private final DSLContext dsl;

    SpringDataAdministratorQueries(SpringDataAdministratorRepository administrators, DSLContext dsl) {
        this.administrators = administrators;
        this.dsl = dsl;
    }

    public Page list(int page, int size) {
        var result = administrators.findAll(
                PageRequest.of(page, size, Sort.by(Sort.Order.asc("username"), Sort.Order.asc("id"))));
        List<AdministratorView> items = result.getContent().stream()
                .map(entity ->
                        new AdministratorView(entity.id, entity.username, entity.displayName, entity.enabled, Set.of()))
                .toList();
        return new Page(items, page, size, result.getTotalElements());
    }

    public AdministratorView find(UUID id) {
        return administrators
                .findById(id)
                .map(entity -> new AdministratorView(
                        entity.id,
                        entity.username,
                        entity.displayName,
                        entity.enabled,
                        Set.copyOf(dsl.fetch(
                                        "SELECT r.code FROM roles r JOIN administrator_roles ar ON ar.role_id = r.id "
                                                + "WHERE ar.administrator_id = ? ORDER BY r.code",
                                        id)
                                .getValues(0, String.class))))
                .orElse(null);
    }

    public List<String> roles() {
        var roles = Roles.ROLES;
        return dsl.select(roles.CODE).from(roles).orderBy(roles.CODE).fetch(roles.CODE);
    }

    public List<Permission> permissions() {
        var permissions = Permissions.PERMISSIONS;
        return dsl.select(permissions.CODE, permissions.AUDIENCE)
                .from(permissions)
                .orderBy(permissions.AUDIENCE, permissions.CODE)
                .fetch(record -> new Permission(record.value1(), record.value2()));
    }
}
