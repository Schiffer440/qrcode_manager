package com.example.qrcode_manager;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sécurité au niveau des lignes (RLS) des tables du schéma public (migration V5, ADR 0015).
 *
 * <p>Sur Supabase, l'API REST donne accès au schéma public avec une clé publique : chaque table doit
 * activer la RLS, sans politique, pour que seul le rôle de Spring (propriétaire des tables) y accède.
 *
 * <p>Chaque test tourne dans une transaction annulée à la fin : la ligne insérée et le rôle créé
 * disparaissent (CREATE ROLE est transactionnel dans PostgreSQL). Créer un rôle demande les droits
 * de superutilisateur, ce qu'est l'utilisateur de la base locale et de la CI (image postgres officielle).
 */
@SpringBootTest
@Transactional
class SecuriteBaseTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void toutesLesTablesDuSchemaPublicOntLaRlsActivee() {
        // Sauf l'historique de Flyway : une migration ne peut pas le modifier (Flyway le verrouille),
        // V5 lui retire à la place les droits des rôles de l'API Supabase.
        List<String> tablesSansRls = jdbc.queryForList("""
            select c.relname from pg_class c
            join pg_namespace n on n.oid = c.relnamespace
            where n.nspname = 'public' and c.relkind in ('r', 'p') and not c.relrowsecurity
              and c.relname <> 'flyway_schema_history'
            order by c.relname
            """, String.class);

        assertThat(tablesSansRls)
            .as("Tables sans RLS : ajouter « enable row level security » dans leur migration (voir V5)")
            .isEmpty();
    }

    @Test
    void aucuneTableNeForceLaRlsPourSonProprietaire() {
        // FORCE ROW LEVEL SECURITY soumettrait aussi Spring (propriétaire) à la RLS sans politique :
        // il ne verrait plus aucune ligne.
        List<String> tablesForcees = jdbc.queryForList("""
            select c.relname from pg_class c
            join pg_namespace n on n.oid = c.relnamespace
            where n.nspname = 'public' and c.relforcerowsecurity
            """, String.class);

        assertThat(tablesForcees).isEmpty();
    }

    @Test
    void unRoleNonProprietaireNeVoitNiNEcritAucuneLigneMalgreSesDroits() {
        jdbc.update("insert into public.salle (numero) values (987654)");
        // Comme le rôle anon de Supabase quand les droits par défaut lui donnent accès aux tables.
        jdbc.execute("create role lecteur_api_test nologin");
        jdbc.execute("grant usage on schema public to lecteur_api_test");
        jdbc.execute("grant select, insert, update, delete on public.salle, public.compte to lecteur_api_test");

        jdbc.execute("set local role lecteur_api_test");
        Integer sallesVues = jdbc.queryForObject("select count(*) from public.salle", Integer.class);
        Integer comptesVus = jdbc.queryForObject("select count(*) from public.compte", Integer.class);
        int sallesModifiees = jdbc.update("update public.salle set numero = numero + 1");
        jdbc.execute("reset role");

        assertThat(sallesVues).isZero();
        assertThat(comptesVus).isZero();
        assertThat(sallesModifiees).isZero();
        // Le propriétaire (le rôle de Spring) voit toujours ses lignes.
        assertThat(jdbc.queryForObject(
            "select count(*) from public.salle where numero = 987654", Integer.class)).isEqualTo(1);
    }
}
