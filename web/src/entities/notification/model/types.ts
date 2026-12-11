export interface Notification {
  id: string;
  userId: string;
  type: string;
  title: string;
  detail?: string | null;
  read: boolean;
  createdAt: string;
}
/** Pantalla que abre una notificación según su tipo; `null` = solo la bandeja. */
export const notificationRoute = (n: Partial<Pick<Notification, "type">>): string | null => {
  if (n.type === "TIME_CLOCK_ROSTER") return "/hr/time-clock/roster";
  if (n.type === "PUNCH_CORRECTION_REQUESTED") return "/hr/time-clock/correcciones";
  if (n.type === "PUNCH_CORRECTION_APPROVED" || n.type === "PUNCH_CORRECTION_REJECTED") return "/mi-jornada";
  if (n.type === "LEAVE_REQUESTED") return "/hr/leave";
  return null;
};
