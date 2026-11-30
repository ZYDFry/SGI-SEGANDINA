import RutaProtegida from "@/components/RutaProtegida";
import { ROLES_TODOS } from "@/lib/roles";
import DetalleCaso from "./DetalleCaso";

/**
 * Detalle del caso (RF-10): el hecho, su estado actual, el historial de estados y, para el Administrador y el
 * Supervisor, las acciones permitidas. El Vigilante solo abre las que registró (la API responde 404 a las demás).
 */
export default function PaginaDetalleCaso() {
  return (
    <RutaProtegida roles={ROLES_TODOS}>
      <DetalleCaso />
    </RutaProtegida>
  );
}
