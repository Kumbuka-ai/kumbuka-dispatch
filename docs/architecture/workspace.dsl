# Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
# SPDX-License-Identifier: AGPL-3.0-only
# This file is part of Kumbuka and is licensed under the GNU Affero
# General Public License v3.0 only. See the LICENSE file in the
# repository root for the full licence text.
#
# The model of kumbuka-dispatch and its views: the single source of every
# diagram under diagrams/. Neighbours are external elements with the name they
# use for themselves. Every element and relation is explained, with its source
# in this repository, in README.md beside this file.
workspace "kumbuka-dispatch" "Architecture of kumbuka-dispatch" {

    !identifiers hierarchical

    model {
        person = person "Person" "Commissions tasks, answers questions, accepts or reworks deliveries and keeps process definitions, through a console or a program."
        agent = softwareSystem "Assistant or agent" "Takes up, performs and delivers tasks, and commissions tasks of its own." {
            tags "External"
        }
        issuer = softwareSystem "OIDC issuer" "The tenant realm that issues the bearer tokens the service accepts." {
            tags "External"
        }
        server = softwareSystem "kumbuka-server" "The platform's management service: scopes, members and the tag vocabulary." {
            tags "External"
            views = container "platform views" "platform.scope_access and platform.tag_access, published in the database the service shares." "PostgreSQL views" {
                tags "Database" "External"
            }
        }

        dispatch = softwareSystem "kumbuka-dispatch" "Commissioned work with an auditable trail: instances of declared processes, their tasks, and every act on them." {
            app = container "dispatch service" "Serves the calls of the verb surface on REST and MCP, checks them and writes their acts." "Java 21, Quarkus 3.33, container image" {
                properties {
                    "modules" "dispatch"
                }

                rest = component "adapter.rest" "REST resources under /api, the request id, the surface header and the mapping of refusals to HTTP." "JAX-RS"
                mcp = component "adapter.mcp" "The MCP endpoint POST /mcp, JSON-RPC 2.0, hand-written." "JAX-RS"
                payload = component "adapter.payload" "Records of every answer and refusal body, and the form checks of request bodies." "Jackson"
                surface = component "surface" "VerbSurface, the one entry of both adapters; the declaration, permissions, refusals and texts." "Java"
                domain = component "domain" "The services of instances, tasks, holdings, deliveries and definitions, the entities and the replaceable checks." "Java, JPA entities"
                repository = component "repository" "The statements of the services against the store and the read of the platform views." "JPA, native SQL"
                platform = component "platform" "The scope directory: resolves a scope name against the platform's read contract." "Java"
                tenancy = component "tenancy" "Binds the configured tenant to every transaction and every migration with a statement of its own (set_config), and refuses a start without one." "Hibernate, CDI, native SQL"
            }
            store = container "dispatch schema" "The store line V1 to V14: 40 tables, row-level security forced on each." "PostgreSQL 16 schema" {
                tags "Database"
            }
        }

        person -> dispatch.app.rest "Commissions, decides and reads" "REST, JSON over HTTPS"
        agent -> dispatch.app.mcp "Calls the tools dispatch_<call>" "MCP, JSON-RPC 2.0 over HTTPS"
        agent -> dispatch.app.rest "Calls the verbs, header Kumbuka-Surface: assistant" "REST, JSON over HTTPS"

        dispatch.app.rest -> dispatch.app.surface "Calls"
        dispatch.app.rest -> dispatch.app.payload "Answers with"
        dispatch.app.mcp -> dispatch.app.surface "Calls"
        dispatch.app.mcp -> dispatch.app.payload "Answers with"
        dispatch.app.payload -> dispatch.app.surface "Reads the declaration from"
        dispatch.app.payload -> dispatch.app.domain "Maps views of"
        dispatch.app.surface -> dispatch.app.domain "Calls the services of"
        dispatch.app.surface -> dispatch.app.platform "Resolves the scope through"
        dispatch.app.platform -> dispatch.app.repository "Reads the scope directory through"
        dispatch.app.domain -> dispatch.app.repository "Reads and writes through"
        dispatch.app.repository -> dispatch.app.domain "Maps the entities of"
        dispatch.app.rest -> dispatch.app.domain "Uses the actor, address and exception types of"
        dispatch.app.mcp -> dispatch.app.domain "Uses the actor and exception types of"
        dispatch.app.rest -> dispatch.app.tenancy "Is marked tenant-bound by, reads the tenant from"
        dispatch.app.mcp -> dispatch.app.tenancy "Is marked tenant-bound by"
        dispatch.app.surface -> dispatch.app.tenancy "Is marked tenant-bound by"
        dispatch.app.platform -> dispatch.app.domain "Raises the exception type of"
        dispatch.app.platform -> dispatch.app.tenancy "Is marked tenant-bound by"
        dispatch.app.domain -> dispatch.app.tenancy "Is bound to the tenant by"
        dispatch.app.repository -> dispatch.app.tenancy "Is bound to the tenant by"

        dispatch.app.repository -> dispatch.store "Reads and writes as role kumbuka_dispatch" "JDBC"
        dispatch.app.repository -> server.views "Reads, SELECT only" "JDBC"
        dispatch.app.tenancy -> dispatch.store "Sets app.tenant_id per transaction and migration" "JDBC"
        dispatch.app -> issuer "Validates bearer tokens against" "OIDC over HTTPS"
    }

    views {
        systemContext dispatch "context" {
            include *
            autoLayout lr
        }
        container dispatch "container" {
            include *
            autoLayout lr
        }
        component dispatch.app "components" {
            include *
            autoLayout lr
        }
        # Colours and strokes come from kumbuka-c4.puml at render time. The one
        # style here is the shape of a store: without it the C4-PlantUML export
        # writes a store as a plain container, and the theme's store styles
        # (container_db, system_db) never apply.
        styles {
            element "Database" {
                shape cylinder
            }
        }
    }
}
