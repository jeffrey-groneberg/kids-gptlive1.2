package de.jeffrey_groneberg.kidsgptlive.dao;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.DailyExpense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface DailyExpenseDao extends JpaRepository<DailyExpense, DailyExpense.Key> {
    List<DailyExpense> findByDayGreaterThanEqualOrderByDay(String day);

    @Query("select coalesce(sum(e.cents), 0) from DailyExpense e where e.day = :day")
    double sumOf(String day);

    @Modifying
    @Transactional
    @Query(nativeQuery = true, value = "insert into daily_expense (day, purpose, cents) values (:day, :purpose, :cents) "
            + "on conflict (day, purpose) do update set cents = daily_expense.cents + excluded.cents")
    void add(String day, String purpose, double cents);
}
