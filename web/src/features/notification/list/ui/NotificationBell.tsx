import { useEffect, useRef, useState } from "react";
import { useDispatch, useSelector } from "react-redux";
import { useNavigate } from "react-router-dom";
import { useTranslation } from "react-i18next";
import { ITText } from "@axzydev/axzy_ui_system";
import { LuBell } from "react-icons/lu";
import type { AppDispatch, RootState } from "@app/store";
import {
  fetchNotifications,
  fetchUnreadCount,
  markAllNotificationsRead,
  markNotificationRead,
  notificationRoute,
  notificationsApi,
  type Notification,
} from "@entities/notification";
import NotificationItem from "./NotificationItem";

const LATEST = 8;

/** Campana del encabezado: contador en vivo (Ably) y los últimos avisos a un clic. */
export default function NotificationBell() {
  const { t } = useTranslation("notifications");
  const dispatch = useDispatch<AppDispatch>();
  const navigate = useNavigate();
  const { items, unreadCount } = useSelector((s: RootState) => s.notifications);
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return undefined;
    dispatch(fetchNotifications(false));
    const close = (event: MouseEvent | KeyboardEvent) => {
      if (event instanceof KeyboardEvent ? event.key === "Escape" : !box.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", close);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", close);
    };
  }, [open, dispatch]);

  const latest = items
    .filter((n) => n.id)
    .slice()
    .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
    .slice(0, LATEST);

  const openItem = (n: Notification) => {
    if (!n.read) dispatch(markNotificationRead(n.id));
    setOpen(false);
    navigate(notificationRoute(n) ?? "/notifications");
  };

  const remove = async (id: string, event: React.MouseEvent) => {
    event.stopPropagation();
    await notificationsApi.remove(id);
    dispatch(fetchNotifications(false));
    dispatch(fetchUnreadCount());
  };

  const label = unreadCount > 0 ? t("bell.labelUnread", { count: unreadCount }) : t("title");

  return (
    <div ref={box} className="relative">
      <button
        type="button"
        onClick={() => setOpen((value) => !value)}
        aria-label={label}
        aria-expanded={open}
        title={label}
        className="relative grid h-9 w-9 cursor-pointer place-items-center rounded-full !border-0 bg-slate-100 text-slate-600 transition hover:bg-slate-200 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[color:var(--color-primary)]"
      >
        <LuBell size={17} />
        {unreadCount > 0 && (
          <span className="absolute -right-0.5 -top-0.5 grid h-[18px] min-w-[18px] place-items-center rounded-full bg-[color:var(--color-danger)] px-1 text-[10.5px] font-bold leading-none text-white tabular-nums">
            {unreadCount > 99 ? "99+" : unreadCount}
          </span>
        )}
      </button>
      {open && (
        <div
          role="dialog"
          aria-label={t("title")}
          className="absolute right-0 top-11 z-50 w-[min(92vw,380px)] rounded-2xl border border-slate-200 bg-white p-2 shadow-xl"
        >
          <div className="flex items-center justify-between px-2 pb-1 pt-1">
            <ITText className="!text-[13px] font-bold">{t("title")}</ITText>
            {unreadCount > 0 && (
              <button
                type="button"
                onClick={() => dispatch(markAllNotificationsRead())}
                className="cursor-pointer !border-0 !bg-transparent text-[12px] font-semibold text-[color:var(--color-primary)] hover:underline"
              >
                {t("markAllRead")}
              </button>
            )}
          </div>
          {latest.length === 0 ? (
            <ITText muted className="block px-2 py-6 text-center !text-[12.5px]">{t("emptyHint")}</ITText>
          ) : (
            <div className="max-h-[60vh] overflow-y-auto">
              {latest.map((n) => (
                <NotificationItem key={n.id} notification={n} onSlotClick={openItem} onDelete={remove} />
              ))}
            </div>
          )}
          <button
            type="button"
            onClick={() => {
              setOpen(false);
              navigate("/notifications");
            }}
            className="mt-1 w-full cursor-pointer rounded-xl !border-0 bg-slate-50 py-2 text-[12.5px] font-semibold text-slate-600 hover:bg-slate-100"
          >
            {t("bell.viewAll")}
          </button>
        </div>
      )}
    </div>
  );
}
