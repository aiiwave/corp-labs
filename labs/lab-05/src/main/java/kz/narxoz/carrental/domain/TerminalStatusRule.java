package kz.narxoz.carrental.domain;

public class TerminalStatusRule implements Rule {

    @Override
    public void check(RentalStatus from, RentalStatus to) {
        if (from == RentalStatus.RENTED) {
            throw new InvalidTransition("RENTED is final, can not move to " + to);
        }
    }
}
