package com.example.order_managment.service;

import com.example.order_managment.OrderStatus;
import com.example.order_managment.PageResponse;
import com.example.order_managment.Role;
import com.example.order_managment.dto.OrderRequest;
import com.example.order_managment.dto.OrderResponse;
import com.example.order_managment.entity.Customer;
import com.example.order_managment.entity.CustomerOrder;
import com.example.order_managment.entity.User;
import com.example.order_managment.exception.InvalidOrderStatusException;
import com.example.order_managment.exception.OrderNotFoundException;
import com.example.order_managment.repository.CustomerOrderRepository;
import com.example.order_managment.repository.CustomerRepository;
import com.example.order_managment.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.internal.matchers.Null;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class OrderServiceTest {

    @Mock
    CustomerOrderRepository orderRepo;

    @InjectMocks
    OrderService orderService;
    @Mock
    UserRepository userRepository;
    Customer customer;
    Authentication adminAuth;
    Authentication userAuth;
    User user;
    @BeforeEach
    void setUp() {
        customer = new Customer();
        customer.setId(10L);
        customer.setName("Test Customer");
        customer.setEmail("test@example.com");
        user = new User();
        user.setUsername("test@example.com");
        user.setCustomer(customer);
        adminAuth = new UsernamePasswordAuthenticationToken("admin@example.com","",List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        userAuth = new UsernamePasswordAuthenticationToken("test@example.com","",List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    @Test
    void fetchesOrdersByCustomerId() {
        CustomerOrder order1 = makeOrder(1L, 25, OrderStatus.PLACED, customer);
        CustomerOrder order2 = makeOrder(2L, 45, OrderStatus.CANCELLED, customer);
        CustomerOrder order3 = makeOrder(3L, 67, OrderStatus.PAID, customer);
        // Give the mock repository some sample data
        when(orderRepo.findByCustomerId(10L))
                .thenReturn(List.of(order1, order2, order3));

        // Call the actual service method
        List<OrderResponse> result =
                orderService.fetchOrderByCustomerId(10L);

        // Check whether the result is correct
        assertEquals(3, result.size());

        when(orderRepo.findByCustomerId(20L))
                .thenReturn(List.of());
        List<OrderResponse> resultNull =  orderService.fetchOrderByCustomerId(20L);
        assertEquals(0, resultNull.size());
    }

    @Test
    void adminCanFetchAnyOrderById(){
        CustomerOrder order = makeOrder(20L, 43, OrderStatus.PLACED, customer);
        when(orderRepo.findById(20L))
                .thenReturn(Optional.of(order));
        OrderResponse result = orderService.fetchOrderByOrderId(20L, adminAuth);
        assertEquals(20L,result.getId());
        verify(userRepository,never()).findByUsername(any());
    }

    @Test
    void adminFetchAllOrder(){
        CustomerOrder order1 = makeOrder(20L, 78, OrderStatus.PAID, customer);
        CustomerOrder order2 = makeOrder(60L, 78, OrderStatus.CANCELLED, customer);
        CustomerOrder order3 = makeOrder(40L, 98, OrderStatus.PLACED, customer);
        Page<CustomerOrder> page = new PageImpl<>(List.of(order1, order2), PageRequest.of(0, 2),3);
        when(orderRepo.findAll(any(Pageable.class)))
                .thenReturn(page);
        PageResponse<OrderResponse> result = orderService.fetchAllOrder(PageRequest.of(0,2));
        assertEquals(2, result.content().size());
        assertEquals(0, result.page());
        assertEquals(3, result.totalElements());
        Page<CustomerOrder> pageWithZeroOrders = new PageImpl<>(List.of(),PageRequest.of(0,3),0);
        when(orderRepo.findAll(any(Pageable.class)))
                .thenReturn(pageWithZeroOrders);
        PageResponse<OrderResponse> result1 = orderService.fetchAllOrder(PageRequest.of(0,3));
        assertEquals(0,result1.content().size());
        assertEquals(0,result1.totalElements());
        assertEquals(0,result1.page());
    }

    @Test
    void placeOrderForAuthenticatedCustomer(){
        OrderRequest order = new OrderRequest();
        order.setAmount(150);
        when(userRepository.findByUsername("test@example.com"))
                .thenReturn(Optional.of(user));
        when(orderRepo.save(any(CustomerOrder.class)))
                .thenAnswer(inv->inv.getArgument(0));
        OrderResponse orderResponse = orderService.orderPlace(order,userAuth);
        assertEquals(150, orderResponse.getAmount());
        assertEquals("PLACED",orderResponse.getStatus());
        assertEquals(10L, orderResponse.getCustomerId());
        verify(orderRepo).save(any(CustomerOrder.class));
    }

    @Test void orderPlacementDeniesUnknownUser() {
        OrderRequest req = new OrderRequest(); req.setAmount(50);
        when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.empty());
        assertThrows(AccessDeniedException.class, () -> orderService.orderPlace(req, userAuth));
        verify(orderRepo, never()).save(any());
    }

    @Test void orderPlacementFailsIfUserHasNoCustomerProfile() {
        User noCustomer = new User();
        noCustomer.setUsername("test@example.com");
        OrderRequest req = new OrderRequest();
        req.setAmount(50);
        when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(noCustomer));
        assertThrows(IllegalArgumentException.class, () -> orderService.orderPlace(req, userAuth));
        verify(orderRepo, never()).save(any());
    }

    @Test void customerCanFetchOwnOrderById() {
        CustomerOrder order = makeOrder(2L, 40, OrderStatus.PLACED, customer);
        when(orderRepo.findById(2L)).thenReturn(Optional.of(order));
        when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(user));
        assertEquals(2L, orderService.fetchOrderByOrderId(2L, userAuth).getId());
    }

    @Test void customerCannotFetchAnotherCustomersOrder() {
        Customer other = new Customer(); other.setId(20L);
        CustomerOrder order = makeOrder(2L, 40, OrderStatus.PLACED, other);
        when(orderRepo.findById(2L)).thenReturn(Optional.of(order));
        when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(user));
        assertThrows(AccessDeniedException.class, () -> orderService.fetchOrderByOrderId(2L, userAuth));
    }

    @Test void fetchingOrderThrowsWhenOrderMissing() {
        when(orderRepo.findById(999L)).thenReturn(Optional.empty());
        assertThrows(OrderNotFoundException.class, () -> orderService.fetchOrderByOrderId(999L, userAuth));
    }

    @Test void customerCanPayPlacedOrder() {
        CustomerOrder order = makeOrder(3L, 100, OrderStatus.PLACED, customer);
        when(orderRepo.findById(3L)).thenReturn(Optional.of(order));
        when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(user));
        OrderResponse response = orderService.pay(3L, userAuth);
        assertEquals("PAID", response.getStatus()); assertEquals(OrderStatus.PAID, order.getStatus());
    }

    @Test void paymentRejectedWhenOrderIsNotPlaced() {
        CustomerOrder order = makeOrder(3L, 100, OrderStatus.PAID, customer);
        when(orderRepo.findById(3L)).thenReturn(Optional.of(order)); when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(user));
        assertThrows(InvalidOrderStatusException.class, () -> orderService.pay(3L, userAuth));
    }

    @Test void paymentDeniedForAnotherCustomerOrder() {
        Customer other = new Customer(); other.setId(20L);
        CustomerOrder order = makeOrder(3L, 100, OrderStatus.PLACED, other);
        when(orderRepo.findById(3L)).thenReturn(Optional.of(order)); when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(user));
        assertThrows(AccessDeniedException.class, () -> orderService.pay(3L, userAuth));
    }

    @Test void paymentThrowsWhenOrderMissing() {
        when(orderRepo.findById(999L)).thenReturn(Optional.empty());
        assertThrows(OrderNotFoundException.class, () -> orderService.pay(999L, userAuth));
    }

    @Test void customerCanCancelPlacedOrder() {
        CustomerOrder order = makeOrder(4L, 100, OrderStatus.PLACED, customer);
        when(orderRepo.findById(4L)).thenReturn(Optional.of(order)); when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(user));
        OrderResponse response = orderService.cancel(4L, userAuth);
        assertEquals("CANCELLED", response.getStatus()); assertEquals(OrderStatus.CANCELLED, order.getStatus());
    }

    @Test void cancellationRejectedWhenOrderIsNotPlaced() {
        CustomerOrder order = makeOrder(4L, 100, OrderStatus.CANCELLED, customer);
        when(orderRepo.findById(4L)).thenReturn(Optional.of(order)); when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(user));
        assertThrows(InvalidOrderStatusException.class, () -> orderService.cancel(4L, userAuth));
    }

    @Test void cancellationDeniedForAnotherCustomerOrder() {
        Customer other = new Customer(); other.setId(20L);
        CustomerOrder order = makeOrder(4L, 100, OrderStatus.PLACED, other);
        when(orderRepo.findById(4L)).thenReturn(Optional.of(order)); when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(user));
        assertThrows(AccessDeniedException.class, () -> orderService.cancel(4L, userAuth));
    }

    @Test void cancellationThrowsWhenOrderMissing() {
        when(orderRepo.findById(999L)).thenReturn(Optional.empty());
        assertThrows(OrderNotFoundException.class, () -> orderService.cancel(999L, userAuth));
    }
    @Test void fetchesOrdersForAuthenticatedCustomer() {
        CustomerOrder order = makeOrder(5L, 80, OrderStatus.PLACED, customer);
        when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.of(user)); when(orderRepo.findByCustomerId(10L)).thenReturn(List.of(order));
        assertEquals(1, orderService.fetchAllOrderCustomer(userAuth).size());
    }

    @Test void customerOrderListDeniedIfUserNotFound() {
        when(userRepository.findByUsername("test@example.com")).thenReturn(Optional.empty());
        assertThrows(AccessDeniedException.class, () -> orderService.fetchAllOrderCustomer(userAuth));
    }

    @Test void returnsPagedOrdersForAdmin() {
        CustomerOrder order = makeOrder(6L, 90, OrderStatus.PLACED, customer);
        Page<CustomerOrder> page = new PageImpl<>(List.of(order), PageRequest.of(0, 5), 1);
        when(orderRepo.findAll(any(Pageable.class))).thenReturn(page);
        PageResponse<OrderResponse> response = orderService.fetchAllOrder(PageRequest.of(0, 5));
        assertEquals(1, response.content().size());
        assertEquals(0, response.page());
        assertEquals(1, response.totalElements());
    }


    private CustomerOrder makeOrder(Long id, double amount, OrderStatus status, Customer owner) {
        CustomerOrder order = new CustomerOrder();
        order.setOrder_id(id);
        order.setAmount(amount);
        order.setStatus(status);
        order.setCustomer(owner);
        return order;
    }


}
