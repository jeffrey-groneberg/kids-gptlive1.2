package de.jeffrey_groneberg.kidsgptlive.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import de.jeffrey_groneberg.kidsgptlive.dao.DailyExpenseDao;
import de.jeffrey_groneberg.kidsgptlive.dao.SettingDao;
import de.jeffrey_groneberg.kidsgptlive.model.Budget;
import de.jeffrey_groneberg.kidsgptlive.model.DailyExpense;
import de.jeffrey_groneberg.kidsgptlive.model.InvalidInputException;
import de.jeffrey_groneberg.kidsgptlive.model.Limit;
import de.jeffrey_groneberg.kidsgptlive.model.Purpose;
import de.jeffrey_groneberg.kidsgptlive.model.Setting;
import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.UsageService;
import de.jeffrey_groneberg.kidsgptlive.service.port.ExpenseBook;
import jakarta.annotation.PreDestroy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Adds up what is spent on each day. A talk leads to some hundred small expenses per minute, so they are collected in memory and
 * written down together every few seconds.
 */
@Service
class UsageServiceImpl implements UsageService, ExpenseBook {
    private static final String LIMIT = "limit";
    /** The day on which there is no limit. */
    private static final String LIMIT_OFF = "limit-off";
    private static final int HIGHEST_LIMIT = 10_000;

    private final DailyExpenseDao expenses;
    private final SettingDao settings;
    private final Clock clock;
    private final Map<DailyExpense.Key, Double> notWrittenYet = new HashMap<>();

    UsageServiceImpl(DailyExpenseDao expenses, SettingDao settings, Clock clock) {
        this.expenses = expenses;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    public void spent(Purpose purpose, double cents) {
        synchronized (notWrittenYet) {
            notWrittenYet.merge(new DailyExpense.Key(today().toString(), purpose), cents, Double::sum);
        }
    }

    @Scheduled(fixedDelay = 5000)
    @PreDestroy
    void writeDown() {
        Map<DailyExpense.Key, Double> now = notWrittenYet();
        now.forEach((key, cents) -> {
            expenses.add(key.day(), key.purpose().name(), cents);
            // Only now, because until it is written somebody could ask for the sum.
            synchronized (notWrittenYet) {
                notWrittenYet.computeIfPresent(key, (same, all) -> all - cents <= 1e-9 ? null : all - cents);
            }
        });
    }

    private Map<DailyExpense.Key, Double> notWrittenYet() {
        synchronized (notWrittenYet) {
            return Map.copyOf(notWrittenYet);
        }
    }

    /** A day begins at midnight in the kitchen, so the container has its time zone and not the one of the data center. */
    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private Map<LocalDate, Map<Purpose, Double>> since(LocalDate first) {
        Map<LocalDate, Map<Purpose, Double>> result = new HashMap<>();
        Map<DailyExpense.Key, Double> open = notWrittenYet();
        expenses.findByDayGreaterThanEqualOrderByDay(first.toString()).forEach(one ->
                result.computeIfAbsent(LocalDate.parse(one.getDay()), day -> new EnumMap<>(Purpose.class)).merge(one.getPurpose(), one.getCents(), Double::sum));
        open.forEach((key, cents) -> {
            LocalDate day = LocalDate.parse(key.day());
            if (!day.isBefore(first)) {
                result.computeIfAbsent(day, added -> new EnumMap<>(Purpose.class)).merge(key.purpose(), cents, Double::sum);
            }
        });
        return result;
    }

    @Override
    public List<Day> days(int count) {
        LocalDate first = today().minusDays(count - 1L);
        Map<LocalDate, Map<Purpose, Double>> known = since(first);
        return IntStream.range(0, count).mapToObj(first::plusDays).map(day -> new Day(day, known.getOrDefault(day, Map.of()))).toList();
    }

    @Override
    public double thisMonth() {
        return since(today().withDayOfMonth(1)).values().stream().flatMap(day -> day.values().stream()).mapToDouble(Double::doubleValue).sum();
    }

    @Override
    public Budget budget() {
        String today = today().toString();
        double open = notWrittenYet().entrySet().stream().filter(entry -> entry.getKey().day().equals(today)).mapToDouble(Map.Entry::getValue).sum();
        return new Budget(expenses.sumOf(today) + open, limit().now());
    }

    @Override
    public Limit limit() {
        String today = today().toString();
        return new Limit(settings.findById(LIMIT).map(Setting::getValue).map(Integer::parseInt).orElse(0),
                settings.findById(LIMIT_OFF).map(Setting::getValue).filter(today::equals).isPresent());
    }

    @Override
    public void limitOffToday(boolean off) {
        settings.save(new Setting(LIMIT_OFF, off ? today().toString() : ""));
    }

    @Override
    public void limit(int cents) {
        if (cents < 0 || cents > HIGHEST_LIMIT) {
            throw new InvalidInputException(Text.LIMIT_TOO_HIGH);
        }
        settings.save(new Setting(LIMIT, String.valueOf(cents)));
    }
}
