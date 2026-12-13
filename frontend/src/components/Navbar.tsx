import { useCallback, useEffect, useRef, useState } from "react";
import { Link, NavLink, useNavigate } from "react-router";
import { Bell, CheckCheck, Menu, Trash2, X } from "lucide-react";
import {
  apiClient,
  clearAccessToken,
  unwrap,
  type Notification,
  type User,
} from "../api";

const NOTIFICATIONS_REFRESH_MS = 60_000;

interface NavbarProps {
  user: User | null;
  onLogout?: () => void;
}

export const Navbar: React.FC<NavbarProps> = ({ user, onLogout }) => {
  const navigate = useNavigate();
  const [notifications, setNotifications] = useState<Notification[]>([]);
  const [dropdownOpen, setDropdownOpen] = useState<boolean>(false);
  const [mobileMenuOpen, setMobileMenuOpen] = useState<boolean>(false);
  const dropdownRef = useRef<HTMLDivElement>(null);

  const unreadCount = notifications.filter((n) => !n.isRead).length;
  const visibleNotifications = user ? notifications : [];

  const fetchNotifications = useCallback(async () => {
    if (!user) return;
    try {
      const data = await unwrap(
        apiClient.GET("/notifications", {
          params: { query: { unreadOnly: false } },
        }),
      );
      setNotifications(data);
    } catch {
      // Erorile 401 sunt gestionate global de authMiddleware
    }
  }, [user]);

  useEffect(() => {
    if (!user) return;
    let cancelled = false;

    unwrap(
      apiClient.GET("/notifications", {
        params: { query: { unreadOnly: false } },
      }),
    )
      .then((data) => {
        if (!cancelled) {
          setNotifications(data);
        }
      })
      .catch(() => {
        // Erorile 401 sunt gestionate global de authMiddleware
      });

    return () => {
      cancelled = true;
    };
  }, [user]);

  // Notificările (ex. memento-urile) sunt generate de server în fundal:
  // reîmprospătăm periodic ca numărul de necitite să fie la zi.
  useEffect(() => {
    if (!user) return;
    const intervalId = window.setInterval(() => {
      void fetchNotifications();
    }, NOTIFICATIONS_REFRESH_MS);
    return () => window.clearInterval(intervalId);
  }, [user, fetchNotifications]);

  const handleMarkAsRead = async (notificationId: number): Promise<void> => {
    try {
      await unwrap(
        apiClient.PATCH("/notifications/{id}/read", {
          params: { path: { id: notificationId } },
        }),
      );
      setNotifications((prev) =>
        prev.map((item) =>
          item.id === notificationId ? { ...item, isRead: true } : item,
        ),
      );
    } catch {
      // Ignoră eroarea tranzitorie la marcare
    }
  };

  // KAN-90: șterge o notificare din istoric
  const handleDelete = async (notificationId: number): Promise<void> => {
    try {
      await unwrap(
        apiClient.DELETE("/notifications/{id}", {
          params: { path: { id: notificationId } },
        }),
      );
      setNotifications((prev) => prev.filter((item) => item.id !== notificationId));
    } catch {
      // Ignoră eroarea tranzitorie la ștergere
    }
  };

  // KAN-90: marchează toate notificările ca citite
  const handleMarkAllAsRead = async (): Promise<void> => {
    try {
      await unwrap(apiClient.POST("/notifications/read-all"));
      setNotifications((prev) => prev.map((item) => ({ ...item, isRead: true })));
    } catch {
      // Ignoră eroarea tranzitorie
    }
  };

  // KAN-90: șterge din istoric toate notificările deja citite
  const handleDeleteRead = async (): Promise<void> => {
    try {
      await unwrap(apiClient.DELETE("/notifications/read"));
      setNotifications((prev) => prev.filter((item) => !item.isRead));
    } catch {
      // Ignoră eroarea tranzitorie
    }
  };

  const handleLogoutClick = (): void => {
    setMobileMenuOpen(false);
    clearAccessToken();
    onLogout?.();
    navigate("/login");
  };

  const navLinkClass = ({ isActive }: { isActive: boolean }): string =>
    isActive
      ? "text-sky-400 font-medium transition-colors"
      : "text-slate-300 hover:text-sky-400 transition-colors";

  // În meniul de mobil linkurile sunt rânduri întregi, ușor de apăsat cu degetul.
  const mobileLinkClass = (state: { isActive: boolean }): string =>
    `block px-2 py-2.5 rounded-md ${navLinkClass(state)}`;

  const navLinks = user
    ? [
        { to: "/facilitati", label: "Facilități" },
        { to: "/rezervarile-mele", label: "Rezervările mele" },
        { to: "/cont", label: "Cont" },
        ...(user.role === "admin" ? [{ to: "/admin", label: "Admin" }] : []),
      ]
    : [];

  return (
    <header className="bg-slate-900 text-white border-b border-slate-800 px-4 md:px-6 py-4">
      <div className="flex items-center justify-between gap-3">
        <Link
          to="/"
          className="flex items-center gap-2 text-lg md:text-xl font-bold text-sky-400 min-w-0"
        >
          <span>⚽</span>
          <span className="truncate">Rezervări Sport USV</span>
        </Link>

        {user ? (
          <div className="flex items-center gap-4 md:gap-6">
            {/* Linkurile apar în bară doar de la lățimea md în sus */}
            <nav className="hidden md:flex items-center gap-6">
              {navLinks.map((link) => (
                <NavLink key={link.to} to={link.to} className={navLinkClass}>
                  {link.label}
                </NavLink>
              ))}
            </nav>

            {/* Popover Notificări */}
            <div className="relative" ref={dropdownRef}>
              <button
                type="button"
                aria-label="Notificări"
                onClick={() => {
                  const next = !dropdownOpen;
                  setDropdownOpen(next);
                  if (next) void fetchNotifications();
                }}
                className="relative flex items-center p-1 text-slate-300 hover:text-white transition-colors cursor-pointer"
              >
                <Bell className="w-5 h-5" />
                {unreadCount > 0 && (
                  <span className="absolute -top-1 -right-1 bg-amber-500 text-[11px] text-slate-950 font-bold rounded-full min-w-4 h-4 px-1 flex items-center justify-center">
                    {unreadCount}
                  </span>
                )}
              </button>

              {dropdownOpen && (
                <div className="fixed inset-x-4 top-16 md:absolute md:inset-x-auto md:right-0 md:top-auto md:mt-3 md:w-80 bg-slate-900 border border-slate-800 rounded-xl shadow-2xl z-50 overflow-hidden">
                  <div className="px-4 py-3 border-b border-slate-800 flex items-center justify-between gap-2">
                    <span className="text-sm font-semibold text-white">
                      Notificări ({unreadCount} necitite)
                    </span>
                    <span className="flex items-center gap-2">
                      <button
                        type="button"
                        title="Marchează toate ca citite"
                        onClick={() => void handleMarkAllAsRead()}
                        className="text-sky-400 hover:text-sky-300 cursor-pointer"
                      >
                        <CheckCheck className="w-4 h-4" />
                      </button>
                      <button
                        type="button"
                        title="Șterge notificările citite din istoric"
                        onClick={() => void handleDeleteRead()}
                        className="text-slate-400 hover:text-rose-400 cursor-pointer"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </span>
                  </div>

                  <div className="max-h-80 overflow-y-auto divide-y divide-slate-800/70">
                    {visibleNotifications.length === 0 ? (
                      <p className="p-4 text-xs text-slate-400 text-center">
                        Nu ai notificări momentan.
                      </p>
                  ) : (
                    visibleNotifications.map((notif) => (
                      <div
                        key={notif.id}
                        className={`p-3.5 text-xs space-y-1.5 transition-colors ${
                          notif.isRead ? "bg-slate-900/50" : "bg-slate-800/40"
                        }`}
                      >
                        <div className="flex items-start justify-between gap-2">
                          <p
                            className={
                              notif.isRead
                                ? "text-slate-400"
                                : "text-slate-100 font-medium"
                            }
                          >
                            {notif.message}
                          </p>
                          <span className="flex items-center gap-1.5 shrink-0">
                            {!notif.isRead && (
                              <button
                                type="button"
                                title="Marchează ca citită"
                                onClick={() => void handleMarkAsRead(notif.id)}
                                className="text-sky-400 hover:text-sky-300 cursor-pointer"
                              >
                                <CheckCheck className="w-4 h-4" />
                              </button>
                            )}
                            <button
                              type="button"
                              title="Șterge din istoric"
                              onClick={() => void handleDelete(notif.id)}
                              className="text-slate-500 hover:text-rose-400 cursor-pointer"
                            >
                              <Trash2 className="w-4 h-4" />
                            </button>
                          </span>
                        </div>
                        <span className="block text-[11px] text-slate-500">
                          {new Date(notif.createdAt).toLocaleString("ro-RO", {
                            dateStyle: "short",
                            timeStyle: "short",
                          })}
                        </span>
                      </div>
                    ))
                  )}
                </div>
              </div>
            )}
          </div>

          <button
            type="button"
            onClick={handleLogoutClick}
            className="hidden md:block bg-slate-800 hover:bg-slate-700 text-sm px-3 py-1.5 rounded-md border border-slate-700 transition-colors cursor-pointer"
          >
            Deconectare
          </button>

          {/* Butonul ☰ apare doar pe ecrane mici */}
          <button
            type="button"
            aria-label={mobileMenuOpen ? "Închide meniul" : "Deschide meniul"}
            aria-expanded={mobileMenuOpen}
            aria-controls="meniu-mobil"
            onClick={() => {
              setMobileMenuOpen((open) => !open);
              setDropdownOpen(false);
            }}
            className="md:hidden p-1 text-slate-300 hover:text-white transition-colors cursor-pointer"
          >
            {mobileMenuOpen ? <X className="w-6 h-6" /> : <Menu className="w-6 h-6" />}
          </button>
        </div>
        ) : (
          <div className="flex items-center gap-1 sm:gap-3 shrink-0">
            <Link
              to="/login"
              className="text-sm text-slate-300 hover:text-white px-2 sm:px-3 py-1.5 transition-colors"
            >
              Autentificare
            </Link>
            <Link
              to="/signup"
              className="bg-sky-500 hover:bg-sky-600 text-white text-sm font-medium px-3 sm:px-4 py-1.5 rounded-md transition-colors"
            >
              Înregistrare
            </Link>
          </div>
        )}
      </div>

      {user && mobileMenuOpen && (
        <nav
          id="meniu-mobil"
          className="md:hidden mt-3 pt-3 border-t border-slate-800 flex flex-col gap-1"
        >
          {navLinks.map((link) => (
            <NavLink
              key={link.to}
              to={link.to}
              className={mobileLinkClass}
              onClick={() => setMobileMenuOpen(false)}
            >
              {link.label}
            </NavLink>
          ))}
          <button
            type="button"
            onClick={handleLogoutClick}
            className="mt-2 w-full bg-slate-800 hover:bg-slate-700 text-sm px-3 py-2 rounded-md border border-slate-700 transition-colors cursor-pointer"
          >
            Deconectare
          </button>
        </nav>
      )}
    </header>
  );
};