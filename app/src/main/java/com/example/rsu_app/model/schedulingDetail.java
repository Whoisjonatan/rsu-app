package com.example.rsu_app.model;

import java.util.List;

/** Detalle de una programación (GET /api/mobile/schedulings/{id}). */
public class schedulingDetail extends scheduling {
    /** Conductor y ayudantes con su asistencia en el turno de ese día. */
    public List<CrewMember> crew;
    /** Todos marcaron entrada (presente o tardanza). */
    public boolean all_present;
    /** Es hoy, el recorrido sigue "programado" y todos asistieron. */
    public boolean can_start;
    /** Por qué todavía no se puede iniciar, o null. */
    public String start_blocker;

    public static class CrewMember {
        public int user_id;
        public String full_name;
        /** "Conductor", "Ayudante 1", "Ayudante 2"... */
        public String role;
        public boolean is_me;
        /** presente, tarde, falta o sin_marcar. */
        public String attendance_status;
        public String attendance_label;
        public String attendance_tone;
        /** Hora de entrada "HH:mm", o null. */
        public String check_in;
        public boolean attended;
    }
}
