#!/bin/bash
# Pierwszy start: odtwarza baze starego systemu z kopii
/opt/firebird/bin/gbak -rep -user SYSDBA /docker-entrypoint-initdb.d/crm.fbk /var/lib/firebird/data/crm.fdb
