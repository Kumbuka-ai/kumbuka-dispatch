-- Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
-- SPDX-License-Identifier: AGPL-3.0-only
-- This file is part of Kumbuka and is licensed under the GNU Affero
-- General Public License v3.0 only. See the LICENSE file in the
-- repository root for the full licence text.

-- The last file of database.before: the roles of this service's schema as a
-- deployment provisions them before the image starts, in the shape
-- tenancy/SubstrateDatabaseResource stages them for the integration tests.
--
-- The migrator: CREATEROLE and nothing more, neither SUPERUSER nor BYPASSRLS;
-- V1 of the store line refuses to migrate under a role carrying either
-- (ERRCODE KD001). CREATE on the database lets Flyway create the schema
-- dispatch, which the migrator then owns.
--
-- The runtime role kumbuka_dispatch is not created here: the platform chain
-- creates it by name (V21 as kumbuka_logbook, renamed by V24), with its grants
-- on the platform's read contract, before this service migrates. V1 of the
-- store line then finds a role it did not create and stops at its ALTER ROLE
-- unless the migrator administers it: the ADMIN OPTION is the provisioning
-- step that order makes necessary. Its password is the fixture's own, as a
-- deployment replaces the chain's placeholder.
--
-- The provider role: BYPASSRLS, and no grant on this service's schema, as
-- SubstrateDatabaseResource stages it; it reaches nothing here, because the
-- boundary to the operator is a missing privilege rather than a filter.
--
-- Idempotent, because the probes share one cluster and roles belong to it.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = 'kumbuka_dispatch_migrator') THEN
        CREATE ROLE kumbuka_dispatch_migrator LOGIN CREATEROLE NOSUPERUSER NOBYPASSRLS
            PASSWORD 'probe-only-dispatch-migrator';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = 'kumbuka_operator') THEN
        CREATE ROLE kumbuka_operator LOGIN BYPASSRLS PASSWORD 'probe-only-operator';
    END IF;
END
$$;

GRANT CREATE ON DATABASE "{database.name}" TO kumbuka_dispatch_migrator;
GRANT kumbuka_dispatch TO kumbuka_dispatch_migrator WITH ADMIN OPTION;
ALTER ROLE kumbuka_dispatch PASSWORD 'probe-only-kumbuka-dispatch';
