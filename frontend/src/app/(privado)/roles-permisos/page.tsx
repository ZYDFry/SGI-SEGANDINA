"use client";

import RutaProtegida from "@/components/RutaProtegida";
import { ROLES_ADMIN } from "@/lib/roles";
import MatrizPermisos from "./MatrizPermisos";

/** Roles y permisos: matriz informativa de lo que puede hacer cada rol. Solo Administrador. */
export default function PaginaRolesPermisos() {
  return (
    <RutaProtegida roles={ROLES_ADMIN}>
      <MatrizPermisos />
    </RutaProtegida>
  );
}
