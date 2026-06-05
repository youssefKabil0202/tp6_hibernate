package org.example;

import org.example.model.Reservation;
import org.example.model.Salle;
import org.example.model.Utilisateur;
import org.example.service.ReservationService;
import org.example.service.ReservationServiceImpl;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;
import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;

public class App {

    private static EntityManagerFactory emf;
    private static ReservationService reservationService;

    public static void main(String[] args) throws InterruptedException {
        emf = Persistence.createEntityManagerFactory("optimistic-locking-demo");
        reservationService = new ReservationServiceImpl(emf);

        initData();

        System.out.println("\n=== Simulation sans retry ===");
        simulateWithoutRetry();

        System.out.println("\n=== Simulation avec retry ===");
        simulateWithRetry();

        emf.close();
    }

    private static void initData() {
        EntityManager em = emf.createEntityManager();
        try {
            em.getTransaction().begin();

            Utilisateur user = new Utilisateur("Dupont", "Jean", "jean@example.com");
            Salle salle = new Salle("Salle A101", 30);
            Reservation reservation = new Reservation(
                    LocalDateTime.now().plusDays(1),
                    LocalDateTime.now().plusDays(1).plusHours(2),
                    "Réunion"
            );
            reservation.setUtilisateur(user);
            reservation.setSalle(salle);

            em.persist(user);
            em.persist(salle);
            em.persist(reservation);

            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) {
                em.getTransaction().rollback();
            }
            e.printStackTrace();
        } finally {
            em.close();
        }
    }

    private static void simulateWithoutRetry() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);

        Thread t1 = new Thread(() -> {
            try {
                latch.await();
                Reservation r = reservationService.findById(1L).get();
                r.setMotif("Modifié par Thread 1");
                reservationService.update(r);
                System.out.println("Thread 1: Succès");
            } catch (Exception e) {
                System.out.println("Thread 1: Échec - " + e.getClass().getSimpleName());
            }
        });

        Thread t2 = new Thread(() -> {
            try {
                latch.await();
                Reservation r = reservationService.findById(1L).get();
                r.setMotif("Modifié par Thread 2");
                reservationService.update(r);
                System.out.println("Thread 2: Succès");
            } catch (Exception e) {
                System.out.println("Thread 2: Échec - " + e.getClass().getSimpleName());
            }
        });

        t1.start();
        t2.start();
        latch.countDown();
        t1.join();
        t2.join();
    }

    private static void simulateWithRetry() throws InterruptedException {
        OptimisticLockingRetryHandler handler = new OptimisticLockingRetryHandler(reservationService, 3);
        CountDownLatch latch = new CountDownLatch(1);

        Thread t1 = new Thread(() -> {
            try {
                latch.await();
                handler.executeWithRetry(1L, r -> r.setMotif("Modifié par Thread 1 (retry)"));
                System.out.println("Thread 1: Succès avec retry");
            } catch (Exception e) {
                System.out.println("Thread 1: Échec final");
            }
        });

        Thread t2 = new Thread(() -> {
            try {
                latch.await();
                handler.executeWithRetry(1L, r -> r.setMotif("Modifié par Thread 2 (retry)"));
                System.out.println("Thread 2: Succès avec retry");
            } catch (Exception e) {
                System.out.println("Thread 2: Échec final");
            }
        });

        t1.start();
        t2.start();
        latch.countDown();
        t1.join();
        t2.join();
    }
}