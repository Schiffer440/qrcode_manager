-- Données de démo, chargées UNIQUEMENT en local : docker-compose ajoute classpath:db/demo à
-- FLYWAY_LOCATIONS, jamais le déploiement (ADR 0010).
--
-- Mêmes comptes que les mocks du front (frontend/src/mocks/data.ts), même mot de passe : demo1234.
-- Le haché BCrypt ci-dessous est celui de « demo1234 » (coût 10). Il n'est valable que pour la démo :
-- ne jamais réutiliser ce mot de passe ni ce haché pour un vrai compte.
--
-- Migration répétable (R__) : rejouée seulement si ce fichier change. Chaque insertion est
-- idempotente (mail unique, « where not exists ») : rejouer le fichier ne crée pas de doublon
-- et ne modifie pas un compte existant.

insert into promotion (nom)
select nom from (values ('B3 Dev'), ('B1 Cyber')) as demo(nom)
where not exists (select 1 from promotion p where p.nom = demo.nom);

insert into compte (role, nom, prenom, mail, mdp)
values
    ('PROF',     'Martin', 'Claire', 'prof@ecole.fr',  '$2a$10$8aznVmCXs58hl2qYbKTDPepo1JCdI8i3ga2Bk9JAVh9J3c5G4HMxu'),
    ('PROF',     'Nguyen', 'Thomas', 'prof2@ecole.fr', '$2a$10$8aznVmCXs58hl2qYbKTDPepo1JCdI8i3ga2Bk9JAVh9J3c5G4HMxu'),
    ('ETUDIANT', 'Durand', 'Alice',  'alice@ecole.fr', '$2a$10$8aznVmCXs58hl2qYbKTDPepo1JCdI8i3ga2Bk9JAVh9J3c5G4HMxu'),
    ('ETUDIANT', 'Petit',  'Bob',    'bob@ecole.fr',   '$2a$10$8aznVmCXs58hl2qYbKTDPepo1JCdI8i3ga2Bk9JAVh9J3c5G4HMxu'),
    ('ETUDIANT', 'Moreau', 'Inès',   'ines@ecole.fr',  '$2a$10$8aznVmCXs58hl2qYbKTDPepo1JCdI8i3ga2Bk9JAVh9J3c5G4HMxu'),
    ('ETUDIANT', 'Leroy',  'Chloé',  'chloe@ecole.fr', '$2a$10$8aznVmCXs58hl2qYbKTDPepo1JCdI8i3ga2Bk9JAVh9J3c5G4HMxu'),
    ('ADMIN',    'Admin',  'Super',  'admin@ecole.fr', '$2a$10$8aznVmCXs58hl2qYbKTDPepo1JCdI8i3ga2Bk9JAVh9J3c5G4HMxu')
on conflict (mail) do nothing;

insert into prof (compte)
select c.id from compte c
where c.mail in ('prof@ecole.fr', 'prof2@ecole.fr')
  and not exists (select 1 from prof p where p.compte = c.id);

insert into eleve (compte, promotion)
select c.id, (select min(p.id) from promotion p where p.nom = demo.promo)
from (values ('alice@ecole.fr', 'B3 Dev'),
             ('bob@ecole.fr',   'B3 Dev'),
             ('ines@ecole.fr',  'B3 Dev'),
             ('chloe@ecole.fr', 'B1 Cyber')) as demo(mail, promo)
join compte c on c.mail = demo.mail
where not exists (select 1 from eleve e where e.compte = c.id);
